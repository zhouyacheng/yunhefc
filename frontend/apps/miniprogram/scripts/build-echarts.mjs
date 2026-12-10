// 生成 MP21 球队看板所需的 ec-canvas 组件与按需裁剪的 ECharts 构建。
// 只注册 bar/pie 与必要组件，控制主包体积；echarts-for-weixin 只提供组件壳，不含 ECharts。
import { createRequire } from 'node:module';
import { cpSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

import { build } from 'esbuild';

const require = createRequire(import.meta.url);
const scriptDir = dirname(fileURLToPath(import.meta.url));
const appDir = join(scriptDir, '..');
const target = join(appDir, 'miniprogram', 'packageDashboard', 'components', 'ec-canvas');
mkdirSync(target, { recursive: true });

const pkgDir = dirname(require.resolve('echarts-for-weixin/package.json'));
const source = join(pkgDir, 'miniprogram_dist');
for (const name of ['index.js', 'index.wxss']) {
  cpSync(join(source, name), join(target, name.replace('index', 'ec-canvas')));
}
// 官方 wxml 首次渲染旧 canvas（data.isUseNewCanvas 初始 false），懒加载 init 时 setData
// 切到 2d canvas 后立即 selectorQuery，命中的可能仍是旧 canvas（node 为空），
// getContext 抛错导致图表空白。基础库 ≥2.9.0 直接渲染 2d canvas，避免切换。
writeFileSync(join(target, 'ec-canvas.wxml'), `<canvas type="2d" class="ec-canvas" canvas-id="{{ canvasId }}" bindinit="init" bindtouchstart="{{ ec.disableTouch ? '' : 'touchStart' }}" bindtouchmove="{{ ec.disableTouch ? '' : 'touchMove' }}" bindtouchend="{{ ec.disableTouch ? '' : 'touchEnd' }}"></canvas>
`);
// 该 npm 组件要求页面通过 WXML 传入 echarts 模块对象；小程序 data 无法持有模块，
// 改为在组件内直接 require 同目录的按需构建，页面只负责 echarts.init。
const ecCanvasPath = join(target, 'ec-canvas.js');
const ecCanvasSource = readFileSync(ecCanvasPath, 'utf8');
// ECharts 5 的 zrender 会对 canvas 调用 addEventListener/removeEventListener，
// 而 echarts-for-weixin@1.0.2 只实现了 ECharts 4 的 attachEvent/detachEvent，
// 缺少这两个方法会让 echarts.init 直接抛错、图表无法创建。触摸事件仍由组件壳的
// touchStart/touchMove/touchEnd 自行派发，这里补 no-op 即可。
const attachEventAnchor = 'WxCanvas.prototype.attachEvent = function attachEvent() {';
const echartsDataAnchor = 'this.data.echarts';
if (!ecCanvasSource.includes(attachEventAnchor) || !ecCanvasSource.includes(echartsDataAnchor)) {
  throw new Error('ec-canvas 源结构已变化，构建补丁锚点失配，请检查 echarts-for-weixin 版本');
}
writeFileSync(ecCanvasPath,
  `const __echarts = require('./echarts').default;\n${ecCanvasSource
    .replaceAll(echartsDataAnchor, '__echarts')
    .replaceAll('_this2.data.echarts', '__echarts')
    .replace(
      attachEventAnchor,
      'WxCanvas.prototype.addEventListener = function addEventListener() {};\n'
        + '  WxCanvas.prototype.removeEventListener = function removeEventListener() {};\n'
        + `  ${attachEventAnchor}`,
    )}`);
// 官方 index.json 只有 {"component":true}，直接重写避免依赖源文件格式。
writeFileSync(join(target, 'ec-canvas.json'), '{"component":true}\n');

const entry = `
import * as echarts from 'echarts/core';
import { BarChart, PieChart } from 'echarts/charts';
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';
echarts.use([BarChart, PieChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);
export default echarts;
`;

await build({
  stdin: { contents: entry, resolveDir: appDir, sourcefile: 'echarts-entry.js' },
  bundle: true,
  minify: true,
  format: 'cjs',
  platform: 'neutral',
  target: ['es2015'],
  define: { 'process.env.NODE_ENV': '"production"' },
  outfile: join(target, 'echarts.js'),
});

const size = readFileSync(join(target, 'echarts.js')).length;
console.log(`echarts(custom) -> ${join(target, 'echarts.js')} (${(size / 1024).toFixed(0)} KiB)`);
