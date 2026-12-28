import { Config } from '@remotion/cli/config';

// 使用本机已安装的 Edge（Chromium），避免 Remotion 默认从 Google CDN 龟速下载浏览器。
Config.setBrowserExecutable('C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe');
Config.setVideoImageFormat('jpeg');
Config.setJpegQuality(98);
Config.setOverwriteOutput(true);
Config.setPixelFormat('yuv420p');
Config.setCodec('h264');
