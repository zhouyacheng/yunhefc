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
for (const name of ['index.js']) {
  cpSync(join(source, name), join(target, name.replace('index', 'ec-canvas')));
}
// 自定义组件宿主节点默认可能是行内元素，页面 wxss 给它设的宽高不会生效（画布 size 高度为 0）；
// 这里显式把宿主与内部 canvas 都设为块级，保证页面样式里的宽高能撑起画布。
writeFileSync(join(target, 'ec-canvas.wxss'), `:host {
  display: block;
}

.ec-canvas {
  display: block;
  width: 100%;
  height: 100%;
}
`);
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
// wx:if 分支刚挂载时，组件内 canvas 2d 节点可能尚未就绪（selectorQuery 取不到 node/size），
// 官方实现直接访问 res[0].node 会抛错导致图表永久空白。这里改为短暂重试后仍失败才放弃。
const newWayStart = ecCanvasSource.indexOf('    initByNewWay: function initByNewWay(callback) {');
const newWayEnd = ecCanvasSource.indexOf('    canvasToTempFilePath: function canvasToTempFilePath(opt) {');
if (newWayStart < 0 || newWayEnd <= newWayStart) {
  throw new Error('ec-canvas 源结构已变化，initByNewWay 定位失败，请检查 echarts-for-weixin 版本');
}
const newWayAnchor = '      // version >= 2.9.0：使用新的方式初始化\n'
  + '      var query = wx.createSelectorQuery().in(this);\n'
  + "      query.select('.ec-canvas').fields({ node: true, size: true }).exec(function (res) {\n"
  + '        var canvasNode = res[0].node;';
let newWaySource = ecCanvasSource.slice(newWayStart, newWayEnd);
if (!newWaySource.includes(newWayAnchor)
  || !newWaySource.endsWith('      });\n    },\n')) {
  throw new Error('ec-canvas 源结构已变化，initByNewWay 补丁锚点失配，请检查 echarts-for-weixin 版本');
}
newWaySource = newWaySource
  .replace(newWayAnchor,
    '      // version >= 2.9.0：使用新的方式初始化（画布节点未就绪时短暂重试）\n'
      + '      var retries = 0;\n'
      + '      function queryCanvas() {\n'
      + '        // 组件内查询使用组件自身的 createSelectorQuery，避免基础库对 .in(this) 作用域处理的差异。\n'
      + '        var query = typeof _this2.createSelectorQuery === \'function\'\n'
      + '          ? _this2.createSelectorQuery()\n'
      + '          : wx.createSelectorQuery().in(_this2);\n'
      + "        query.select('.ec-canvas').fields({ node: true, size: true }).exec(function (res) {\n"
      + '          var hit = res && res[0];\n'
      + '          if ((!hit || !hit.node || !hit.width || !hit.height) && retries < 10) {\n'
      + '            retries += 1;\n'
      + '            setTimeout(queryCanvas, 50);\n'
      + '            return;\n'
      + '          }\n'
      + '          if (!hit || !hit.node || !hit.width || !hit.height) {\n'
      + "            console.error('ec-canvas 画布节点未就绪，图表未初始化', JSON.stringify({ found: !!(res && res.length), hasNode: !!(hit && hit.node), width: hit && hit.width, height: hit && hit.height }));\n"
      + '            return;\n'
      + '          }\n'
      + '          var canvasNode = hit.node;')
  .replaceAll('res[0].width', 'hit.width')
  .replaceAll('res[0].height', 'hit.height')
  .replace(/\n      \}\);\n    \},\n$/, '\n        });\n      }\n      queryCanvas();\n    },\n');
const patchedNewWay = ecCanvasSource.slice(0, newWayStart)
  + newWaySource
  + ecCanvasSource.slice(newWayEnd);
writeFileSync(ecCanvasPath,
  `const __echarts = require('./echarts').default;\n${patchedNewWay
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
