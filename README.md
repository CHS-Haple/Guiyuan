<!-- markdownlint-disable MD033 MD041 -->
<div align="center">

# 归元 · Guiyuan

为 HyperOS 4 打造的一体化状态栏图标

A customizable, unified status indicator for HyperOS 4.

[![Release](https://img.shields.io/github/v/release/CHS-Haple/Guiyuan?label=release)](https://github.com/CHS-Haple/Guiyuan/releases/latest)
[![Build](https://github.com/CHS-Haple/Guiyuan/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/CHS-Haple/Guiyuan/actions/workflows/build.yml)
[![Codacy grade](https://app.codacy.com/project/badge/Grade/63ec257a80af481bb4647e7a04137422)](https://app.codacy.com/gh/CHS-Haple/Guiyuan/dashboard?utm_source=gh&utm_medium=referral&utm_content=&utm_campaign=Badge_grade)
![HyperOS 4](https://img.shields.io/badge/HyperOS-4%20only-0078D4)
![Modern Xposed API](https://img.shields.io/badge/Modern%20Xposed%20API-102-5965BB)
[![GPL-3.0-only](https://img.shields.io/badge/license-GPL--3.0--only-238636)](LICENSE)

[简体中文](#简体中文) · [English](#english)

[下载 / Download][releases] · [更新日志 / Changelog](CHANGELOG.md) ·
[问题反馈 / Issues][issues] · [支持归元 / Support](docs/SUPPORT.md)

</div>

<details>
<summary>项目资源 / Project resources</summary>

- 安全 / Security:
  [安全政策 / Security](SECURITY.md) ·
  [私密漏洞报告 / Report][security-report]
- 协议与许可 / Policies and licenses:
  [隐私政策 / Privacy](PRIVACY.md) ·
  [使用条款 / Terms](TERMS.md) ·
  [第三方许可 / Notices](third_party/NOTICE.md)

</details>
<!-- markdownlint-enable MD033 MD041 -->

---

## 简体中文

归元是一款免费开源的 LSPosed 模块，将电量、移动网络和 Wi-Fi 整合为一体化
状态栏图标，支持自定义布局、颜色、尺寸、字重与显示场景。

以下介绍基于当前源码，正式版功能详见对应更新日志。

### 主要功能

| 功能 | 说明 |
| --- | --- |
| 内容布局 | 网络信息居中、电量数字居中、信号强度居中，三种布局独立记忆设置。 |
| 信号与双卡 | 支持单卡、双卡信号显示，以及适用的弧形、横向和双侧分布样式。 |
| 网络状态 | 根据系统状态显示 Wi-Fi、移动制式、热点、飞行模式及无 SIM 卡等信息。 |
| 电量与充电 | 电量环、可选电量数字、充电闪电，支持充电图标位置与低电量阈值调整。 |
| 视觉调节 | 按适用布局调整图标大小、字重、偏移及电量环避让；可选择字体家族和字重调节方案。 |
| 显示场景 | 支持状态栏、锁屏和息屏显示（AOD），后两者可独立控制。控制中心完全展开时保留原生显示。 |

- **Wi-Fi 标准：** 支持关闭、跟随系统和始终显示三种模式，仅在获得有效代数信息时显示。
- **VPN 网络颜色：** VPN 启用时，Wi-Fi 与移动制式可共用自定义颜色，默认保持原有配色。
- **底部指示器：** 双卡双侧分布支持底部网络活动指示器和充电闪电，充电闪电优先显示。
- **电量配色：** 支持预设与自定义方案，分别设置常规、省电、性能、超级省电、充电及低电量颜色。

部分调节选项取决于当前布局、图标状态与字体支持情况。

### 配套应用

- **预览沙盒：** 模拟电量、充电、Wi-Fi、移动信号和 VPN 等状态，
  查看图标效果，不改变实际电池与网络状态。
- **外观设置：** MIUIX 界面，支持浅色、深色、动态配色、界面缩放、
  顶栏渐进模糊，以及标准、模糊、柔光玻璃和液态玻璃导航样式。
- **配置管理：** 功能搜索、备份与恢复、重置设置。
- **诊断与维护：** 按需诊断、日志导出、兼容框架下的热重载，以及可选的系统设置快捷入口。

### 兼容性

| 项目 | 要求 |
| --- | --- |
| 系统 | Xiaomi HyperOS 4 |
| 框架 | 兼容 Modern Xposed API 102 的 LSPosed 环境 |
| 当前适配基线 | Xiaomi 15 Pro · HyperOS `4.0.5.0` · SystemUI `17.03.260226.r` |
| 必需作用域 | SystemUI |
| 可选作用域 | 设置（仅用于系统设置快捷入口） |

归元仅支持 HyperOS 4。其他机型及 SystemUI 版本尚未全部验证，无法可靠识别
系统状态或界面结构时，优先保留原生显示。常规设置无需额外 Root 授权，
部分诊断和进程维护操作需要 Root。

### 安装与使用

1. 通过顶部下载入口安装正式签名 APK。
2. 在 LSPosed 管理器中启用归元，授权 SystemUI 作用域。
3. 按框架要求重启相关系统进程，打开归元完成首次使用引导。
4. 在功能页调整图标，通过预览沙盒查看效果。

升级归元或系统前建议备份配置。如遇 SystemUI 异常，请在 LSPosed 管理器中
停用归元，并按框架要求重启相关进程以恢复原生显示。

### 常见问题

- **启用后没有生效？** 检查模块是否启用、SystemUI 作用域是否生效，并按框架要求
  重启相关进程。未适配的场景可能保留原生显示。
- **热重载能代替重启吗？** 热重载依赖兼容的框架服务，不能替代所有场景下的
  SystemUI 重启。热重载失败或框架要求重启时，请按提示操作。

### 问题反馈

反馈故障或兼容性问题时，请提供机型、HyperOS、SystemUI、归元版本及复现步骤，
必要时附上脱敏诊断日志。安全漏洞请通过顶部「项目资源」中的私密入口报告。

---

## English

Guiyuan is a free, open-source LSPosed module that combines battery, cellular
and Wi-Fi information into a unified status indicator with customizable
layouts, colors, size, weight and display scenes.

Features below reflect the current source. See the corresponding release
notes for stable releases.

### Features

| Feature | Description |
| --- | --- |
| Content layouts | Network info centered, battery number centered and signal strength centered, with independently remembered settings. |
| Signal and dual SIM | Single- and dual-SIM presentation, with curved, horizontal and two-sided arrangements where applicable. |
| Network status | System-aware Wi-Fi, mobile network type, hotspot, airplane mode and no-SIM states. |
| Battery and charging | Battery ring, optional numeric readout and charging bolt, with charging icon placement and low-battery threshold controls. |
| Visual controls | Layout-specific size, weight, offsets and battery-ring clearance; selectable font family and weight adjustment method. |
| Display scenes | Status bar, with independent lock screen and always-on display (AOD) controls. Fully expanded Control Center retains native presentation. |

- **Wi-Fi standard:** Off, Follow system and Always show modes; displayed
  only when valid generation information is available.
- **VPN network color:** Wi-Fi and mobile network type can share a custom
  color while VPN is active; existing colors are retained by default.
- **Bottom indicators:** two-sided dual-SIM layouts support network activity
  and charging indicators, with charging taking priority.
- **Battery colors:** preset and custom schemes for normal, power saving,
  performance, super power saving, charging and low-battery states.

Available controls depend on the layout, icon state and font capabilities.

### Companion app

- **Preview Sandbox:** simulate battery, charging, Wi-Fi, cellular signal
  and VPN states without changing the real battery or network state.
- **Appearance:** MIUIX interface, light and dark themes, dynamic colors,
  UI scaling, progressive top-bar blur, and Standard, Blur, Soft Glass and
  Liquid Glass navigation styles.
- **Configuration:** feature search, backup, restore and reset.
- **Maintenance:** on-demand diagnostics, log export, Hot Reload with a
  compatible framework, and an optional system Settings shortcut.

### Compatibility

| Area | Requirement |
| --- | --- |
| OS | Xiaomi HyperOS 4 |
| Framework | LSPosed compatible with Modern Xposed API 102 |
| Current compatibility baseline | Xiaomi 15 Pro · HyperOS `4.0.5.0` · SystemUI `17.03.260226.r` |
| Required scope | SystemUI |
| Optional scope | Settings (only for the system Settings shortcut) |

Guiyuan supports HyperOS 4 only. Not all devices and SystemUI builds have
been verified. Native presentation takes priority when system state or
interface structure cannot be reliably identified. Regular settings need no
additional Root grant; some diagnostics and process maintenance require Root.

### Installation and usage

1. Install the signed stable APK using the download link above.
2. Enable Guiyuan in your LSPosed manager and authorize the SystemUI scope.
3. Restart the relevant system process as required by the framework, then
   open Guiyuan and complete the first-run guide.
4. Customize the indicator on the Features page and check the Preview Sandbox.

Back up your configuration before upgrading Guiyuan or the OS. If SystemUI
becomes unstable, disable Guiyuan in your LSPosed manager and restart the
relevant process as required to restore native presentation.

### Frequently asked questions

- **Why is the indicator not showing?** Check that the module is enabled
  and its SystemUI scope is active, then restart the relevant process as
  required by the framework. Unsupported scenes may retain native presentation.
- **Can Hot Reload replace a restart?** Hot Reload requires a compatible
  framework service and cannot replace a SystemUI restart in every scenario.
  Follow the prompt if Hot Reload fails or the framework requires a restart.

### Feedback

When reporting bugs or compatibility issues, include the device, HyperOS,
SystemUI and Guiyuan versions, reproduction steps, and relevant diagnostic
logs with sensitive data removed. Report vulnerabilities through the private
reporting link under Project resources above.

---

## 代码质量 · Code quality

[![Unit-test coverage](https://app.codacy.com/project/badge/Coverage/63ec257a80af481bb4647e7a04137422)](https://app.codacy.com/gh/CHS-Haple/Guiyuan/dashboard?utm_source=gh&utm_medium=referral&utm_content=&utm_campaign=Badge_coverage)

覆盖率基于 JVM 单元测试，不代表实机测试覆盖范围。
Coverage reflects JVM unit tests, not on-device validation.

---

## 开源许可 · License

归元是独立开源项目，采用 GPL-3.0-only 开源许可。第三方依赖与资源保留各自的许可。

Guiyuan is an independent open-source project licensed under GPL-3.0-only.
Third-party dependencies and assets retain their respective licenses.

[releases]: https://github.com/CHS-Haple/Guiyuan/releases
[issues]: https://github.com/CHS-Haple/Guiyuan/issues
[security-report]: https://github.com/CHS-Haple/Guiyuan/security/advisories/new
