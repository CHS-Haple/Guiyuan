<!-- markdownlint-disable MD033 MD041 -->
<div align="center">

# 归元 · Guiyuan

为 HyperOS 4 打造的一体化状态栏图标

A customizable, unified status indicator for HyperOS 4.

[![Release](https://img.shields.io/github/v/release/CHS-Haple/Guiyuan?label=release)](https://github.com/CHS-Haple/Guiyuan/releases/latest)
[![Build](https://github.com/CHS-Haple/Guiyuan/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/CHS-Haple/Guiyuan/actions/workflows/build.yml)
![HyperOS 4](https://img.shields.io/badge/HyperOS-4%20only-0078D4)
![Modern Xposed API](https://img.shields.io/badge/Modern%20Xposed%20API-102-5965BB)
![GPL-3.0-only](https://img.shields.io/badge/license-GPL--3.0--only-238636)

[简体中文](#简体中文) · [English](#english)

[下载 / Download][releases] · [更新日志 / Changelog](CHANGELOG.md) ·
[问题反馈 / Issues][issues]

</div>
<!-- markdownlint-enable MD033 MD041 -->

---

## 简体中文

归元是一款免费、开源的 LSPosed 模块，将电池电量、移动网络和 Wi-Fi
整合为一个紧凑的状态栏图标。通过配套应用，可以按自己的使用习惯调整图标布局、
颜色、尺寸、字重与显示场景。

以下功能以当前分支源码为准，已发布版本的实际功能以对应更新日志为准。

### 主要功能

| 功能 | 说明 |
| --- | --- |
| 内容布局 | 网络信息居中、电量数字居中、信号强度居中，三种布局独立记忆设置。 |
| 信号与双卡 | 支持单卡、双卡信号显示，提供弧形、横向及双侧分布等适用样式。 |
| 网络状态 | 根据系统状态显示 Wi-Fi、移动制式、热点、飞行模式、无 SIM 卡等信息。支持 Wi-Fi 标准标识和 VPN 网络颜色设置。 |
| 电量与充电 | 电量环、可选电量数字、充电闪电；支持电量配色方案、低电量阈值及充电图标位置调整。 |
| 视觉调节 | 按适用布局调整图标大小、字重、偏移及电量环避让；可选择字体家族和字重调节方案。 |
| 多场景显示 | 支持状态栏，以及独立控制的锁屏和 AOD 显示。控制中心完全展开时保留系统原生状态栏。 |

**网络显示。** Wi-Fi 标准提供关闭、跟随系统、始终显示三种模式，
仅在能够取得有效系统信息时显示相应代数。VPN 网络颜色可为 Wi-Fi 和移动制式
设置独立颜色；双卡双侧分布支持底部网络活动指示器及底部充电闪电，
两者同时适用时优先显示充电闪电。

**电量配色。** 可使用内置配色方案或自定义方案，分别设置常规、省电、
性能、超级省电、充电和低电量状态的颜色。部分尺寸、位置和字重选项取决于
当前布局、图标状态及系统字体的实际能力。

### 配套应用

- **预览沙盒：** 模拟电量、充电、Wi-Fi、移动信号等状态，
  预览不同组合下的显示效果，不修改真实的电池与网络状态。
- **外观设置：** MIUIX 界面，支持浅色、深色、动态配色、界面缩放、
  顶栏渐进模糊，以及标准、模糊、柔光玻璃和液态玻璃导航样式。
- **配置管理：** 功能搜索、配置备份与恢复、恢复默认设置。
- **诊断与维护：** 按需诊断、日志导出、兼容框架下的热重载，以及可选的系统设置快捷入口。

### 兼容性

| 项目 | 要求 |
| --- | --- |
| 系统 | Xiaomi HyperOS 4 |
| 框架 | 兼容 Modern Xposed API 102 的 LSPosed 环境 |
| 当前适配基线 | Xiaomi 15 Pro · HyperOS `4.0.5.0` · SystemUI `17.03.260226.r` |
| 必需作用域 | SystemUI |
| 可选作用域 | 设置（仅用于系统设置快捷入口） |

归元目前仅面向 HyperOS 4，不支持 HyperOS 3。不同机型及系统版本的
SystemUI 实现可能存在差异，未验证的环境不保证兼容；当无法可靠识别系统状态或
宿主结构时，模块优先保留原生显示。配套应用的常规设置不需要额外 Root 授权，
部分诊断及系统进程维护操作需要 Root。

### 安装与使用

1. 通过顶部下载入口获取正式签名 APK 并安装。
2. 在 LSPosed 管理器中启用归元，授权 SystemUI 作用域。
3. 按框架要求重启相关系统进程，打开归元完成首次使用引导。
4. 在功能页调整图标，在预览沙盒中查看效果，按需配置其他设置。

升级归元或系统前建议备份配置。如遇 SystemUI 异常，请在 LSPosed 管理器中
停用归元，并按框架要求重启相关进程以恢复原生显示。

### 问题反馈

反馈故障或兼容性问题时，请提供机型、HyperOS、SystemUI、归元版本及复现步骤，
必要时附上已移除敏感信息的诊断日志。安全漏洞请通过文末私密入口报告。

---

## English

Guiyuan is a free, open-source LSPosed module that combines battery, cellular
and Wi-Fi information into one compact status indicator. Its companion app
lets you customize the layout, colors, size, weight and display scenes.

The features below describe the current branch. For published APKs, refer to
the corresponding release notes.

### Features

| Feature | Description |
| --- | --- |
| Content layouts | Network info centered, battery number centered and signal strength centered, with independently remembered settings. |
| Signal and dual SIM | Single- and dual-SIM presentation, with curved, horizontal and two-sided arrangements where applicable. |
| Network status | System-aware Wi-Fi, mobile network type, hotspot, airplane mode and no-SIM states; configurable Wi-Fi standard and VPN network color. |
| Battery and charging | Battery ring, optional numeric readout and charging bolt; battery color schemes, low-battery threshold and charging icon placement. |
| Visual controls | Layout-specific size, weight, offsets and battery-ring clearance; selectable font family and weight adjustment method. |
| Display scenes | Status bar, independently configurable lock screen and AOD. Fully expanded Control Center retains the native status presentation. |

**Network display.** Wi-Fi standard display offers Off, Follow system and
Always show modes, subject to valid system information. A VPN network color
can override the Wi-Fi and mobile network type colors. Two-sided dual-SIM
layouts support a bottom network activity indicator and charging bolt,
with charging taking priority when both apply.

**Battery colors.** Use built-in or custom schemes for normal, power saving,
performance, super power saving, charging and low-battery states. Available
size, placement and weight controls depend on the layout, icon state and
actual system font capabilities.

### Companion app

- **Preview Sandbox:** simulate battery, charging, Wi-Fi and cellular signal
  states without changing the real battery or network state.
- **Appearance:** MIUIX interface, light and dark themes, dynamic colors,
  UI scaling, progressive top-bar blur, and standard, blur, glass and
  liquid glass navigation styles.
- **Configuration:** feature search, settings backup and restore, and reset
  to defaults.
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

Guiyuan targets HyperOS 4 only, not HyperOS 3. SystemUI implementations
vary across devices and releases; unverified environments are not guaranteed
to work. When system state or host structure cannot be reliably identified,
Guiyuan prioritizes native presentation. Ordinary companion-app settings
require no additional Root grant; some diagnostic and process-maintenance
operations require Root.

### Installation and usage

1. Use the download link above to get and install the signed APK.
2. Enable Guiyuan in your LSPosed manager and authorize the SystemUI scope.
3. Restart the relevant system process as required by the framework, then
   open Guiyuan and complete the first-run guide.
4. Customize the indicator on the Features page, check the Preview Sandbox,
   and adjust other settings as needed.

Back up your configuration before upgrading Guiyuan or the OS. If SystemUI
becomes unstable, disable Guiyuan in your LSPosed manager and restart the
relevant process as required to restore native presentation.

### Feedback

When reporting bugs or compatibility issues, include the device, HyperOS,
SystemUI and Guiyuan versions, reproduction steps, and relevant diagnostic
logs with sensitive data removed. Report vulnerabilities privately using the
link in the resources section below.

---

## 项目资源 · Project resources

| 分类 / Category | 入口 / Links | 说明 / Description |
| --- | --- | --- |
| 开发 / Development | [开发文档 / Developer docs](docs/README.md) · [贡献指南 / Contributing](CONTRIBUTING.md) | 了解架构、开发流程与贡献规范。 / Architecture, development workflow and contribution guidelines. |
| 安全 / Security | [安全政策 / Security policy](SECURITY.md) · [私密漏洞报告 / Private vulnerability report][security-report] | 安全漏洞请私密报告，不要公开披露。 / Report vulnerabilities privately. |
| 支持 / Support | [支持归元 / Support Guiyuan](docs/SUPPORT.md) | 免费开源，自愿支持。 / Free and open source; support is voluntary. |
| 用户协议 / User policies | [隐私政策 / Privacy](PRIVACY.md) · [使用条款 / Terms](TERMS.md) | 数据处理与使用约定。 / Data handling and terms of use. |

### 开源许可 · License

归元采用 [GPL-3.0-only](LICENSE) 开源许可。第三方依赖与资源保留各自的许可，
详见[第三方授权声明 / Third-party notices](third_party/NOTICE.md)。

Guiyuan is licensed under GPL-3.0-only. Third-party dependencies and assets
retain their respective licenses.

归元是独立开源项目，不隶属于 Xiaomi、LSPosed 或 MIUIX，也不代表其官方立场。

Guiyuan is an independent project, not affiliated with or endorsed by Xiaomi,
LSPosed or MIUIX.

[releases]: https://github.com/CHS-Haple/Guiyuan/releases
[issues]: https://github.com/CHS-Haple/Guiyuan/issues
[security-report]: https://github.com/CHS-Haple/Guiyuan/security/advisories/new
