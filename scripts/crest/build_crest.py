#!/usr/bin/env python3
"""队徽资产生成：去除黑色背景、Gamma 提亮、等比缩放为透明 PNG。

用法：
  python3 scripts/crest/build_crest.py new_logo.jpg \
    --out frontend/apps/web/src/assets/crest.png \
    --out frontend/apps/miniprogram/miniprogram/assets/crest.png

参数：
  --threshold  背景判定阈值（RGB 最大值 ≤ 阈值且与边框连通），默认 20
  --gamma      提亮 Gamma（越小越亮，1.0 为原图），默认 0.55
  --height     输出高度（宽度等比），默认 235
"""

import argparse
import struct
import zlib
from collections import deque


def decode_rgba(png_path):
    data = open(png_path, 'rb').read()
    if data[:8] != b'\x89PNG\r\n\x1a\n':
        raise SystemExit(f'输入不是 PNG：{png_path}')
    pos = 8
    idat = b''
    width = height = 0
    while pos < len(data):
        length, = struct.unpack('>I', data[pos:pos + 4])
        chunk = data[pos + 4:pos + 8]
        payload = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if chunk == b'IHDR':
            width, height, depth, color_type, _, _, _ = struct.unpack('>IIBBBBB', payload)
            if depth != 8 or color_type != 6:
                raise SystemExit('仅支持 8 位 RGBA PNG')
        elif chunk == b'IDAT':
            idat += payload
    raw = zlib.decompress(idat)
    stride = width * 4
    prev = bytearray(stride)
    pixels = bytearray()
    i = 0
    for _ in range(height):
        filter_type = raw[i]
        i += 1
        line = bytearray(raw[i:i + stride])
        i += stride
        if filter_type == 1:
            for x in range(4, stride):
                line[x] = (line[x] + line[x - 4]) & 255
        elif filter_type == 2:
            for x in range(stride):
                line[x] = (line[x] + prev[x]) & 255
        elif filter_type == 3:
            for x in range(stride):
                a = line[x - 4] if x >= 4 else 0
                line[x] = (line[x] + ((a + prev[x]) >> 1)) & 255
        elif filter_type == 4:
            for x in range(stride):
                a = line[x - 4] if x >= 4 else 0
                b = prev[x]
                c = prev[x - 4] if x >= 4 else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                predictor = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                line[x] = (line[x] + predictor) & 255
        pixels += line
        prev = line
    return width, height, pixels


def encode_rgba(width, height, pixels):
    raw = bytearray()
    stride = width * 4
    for y in range(height):
        raw.append(0)
        raw += pixels[y * stride:(y + 1) * stride]

    def chunk(tag, payload):
        return struct.pack('>I', len(payload)) + tag + payload + struct.pack(
            '>I', zlib.crc32(tag + payload) & 0xFFFFFFFF
        )

    return (
        b'\x89PNG\r\n\x1a\n'
        + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0))
        + chunk(b'IDAT', zlib.compress(bytes(raw), 9))
        + chunk(b'IEND', b'')
    )


def remove_black_background(width, height, pixels, threshold):
    def max_channel(index):
        o = index * 4
        return max(pixels[o], pixels[o + 1], pixels[o + 2])

    removed = bytearray(width * height)
    queue = deque()
    for x in range(width):
        for y in (0, height - 1):
            idx = y * width + x
            if max_channel(idx) <= threshold and not removed[idx]:
                removed[idx] = 1
                queue.append((x, y))
    for y in range(height):
        for x in (0, width - 1):
            idx = y * width + x
            if max_channel(idx) <= threshold and not removed[idx]:
                removed[idx] = 1
                queue.append((x, y))
    while queue:
        x, y = queue.popleft()
        for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
            if 0 <= nx < width and 0 <= ny < height:
                idx = ny * width + nx
                if not removed[idx] and max_channel(idx) <= threshold:
                    removed[idx] = 1
                    queue.append((nx, ny))
    for idx in range(width * height):
        if removed[idx]:
            o = idx * 4
            pixels[o] = pixels[o + 1] = pixels[o + 2] = pixels[o + 3] = 0


def apply_gamma(width, height, pixels, gamma):
    lut = [min(255, round(255 * ((v / 255) ** gamma))) for v in range(256)]
    for idx in range(width * height):
        o = idx * 4
        if pixels[o + 3]:
            pixels[o] = lut[pixels[o]]
            pixels[o + 1] = lut[pixels[o + 1]]
            pixels[o + 2] = lut[pixels[o + 2]]


def resize_premultiplied(width, height, pixels, out_width, out_height):
    # 使用预乘 Alpha 的双线性缩放，避免透明边缘产生暗边。
    out = bytearray(out_width * out_height * 4)
    scale_x = width / out_width
    scale_y = height / out_height
    for oy in range(out_height):
        sy = (oy + 0.5) * scale_y - 0.5
        y0 = max(0, min(height - 1, int(sy)))
        y1 = min(height - 1, y0 + 1)
        wy = max(0.0, min(1.0, sy - y0))
        for ox in range(out_width):
            sx = (ox + 0.5) * scale_x - 0.5
            x0 = max(0, min(width - 1, int(sx)))
            x1 = min(width - 1, x0 + 1)
            wx = max(0.0, min(1.0, sx - x0))
            r = g = b = a = 0.0
            for cx, cwx, px in ((x0, 1 - wx, 0), (x1, wx, 1)):
                for cy, cwy, py in ((y0, 1 - wy, 0), (y1, wy, 1)):
                    weight = cwx * cwy
                    o = (cy * width + cx) * 4
                    alpha = pixels[o + 3] / 255.0
                    r += pixels[o] * alpha * weight
                    g += pixels[o + 1] * alpha * weight
                    b += pixels[o + 2] * alpha * weight
                    a += alpha * weight
            oo = (oy * out_width + ox) * 4
            if a > 0:
                out[oo] = min(255, round(r / a))
                out[oo + 1] = min(255, round(g / a))
                out[oo + 2] = min(255, round(b / a))
                out[oo + 3] = min(255, round(a * 255))
    return out


def main():
    parser = argparse.ArgumentParser(description='生成透明提亮队徽 PNG')
    parser.add_argument('input', help='源图 PNG 路径（8 位 RGBA）')
    parser.add_argument('--out', action='append', required=True, help='输出路径，可重复')
    parser.add_argument('--threshold', type=int, default=20, help='背景判定阈值，默认 20')
    parser.add_argument('--gamma', type=float, default=0.55, help='提亮 Gamma，默认 0.55')
    parser.add_argument('--height', type=int, default=235, help='输出高度，默认 235')
    args = parser.parse_args()

    width, height, pixels = decode_rgba(args.input)
    remove_black_background(width, height, pixels, args.threshold)
    apply_gamma(width, height, pixels, args.gamma)
    out_width = round(width * args.height / height)
    resized = resize_premultiplied(width, height, pixels, out_width, args.height)
    png = encode_rgba(out_width, args.height, resized)
    for path in args.out:
        with open(path, 'wb') as f:
            f.write(png)
        print(f'{path}: {out_width}x{args.height}, {len(png)} bytes')


if __name__ == '__main__':
    main()
