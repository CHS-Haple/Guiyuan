# Changelog · 更新日志

This file documents **formal Guiyuan releases starting with 1.0.0**. As the
first stable release, the 1.0.0 entry introduces the product rather than
comparing it with an earlier stable release. Earlier development, internal-test
and build history remains in Git commits, pull requests and CI records, not in
this public changelog.

Formal releases appear newest first, with **equivalent Simplified Chinese and
English notes**. Subsequent releases group user-facing changes under **Added,
Improved, Fixed, Removed, and Upstream dependency updates** when applicable;
omit empty categories and add concise compatibility notes where needed.
Use a bold item title without a trailing colon on its own line, followed by
indented descriptions. Reuse exact titles for the same scope when possible;
list dependency transitions separately as old → new whenever practical.
Build-by-Build history, abandoned experiments and unpublished candidates are not
release notes.

本文件仅记录归元自 **1.0.0** 起正式发布的版本。1.0.0
为首次正式版，以下内容介绍应用能力，并非相对旧正式版的变更。此前的开发、内测与构建记录保留在 Git 提交、PR 和 CI 历史中，不列入公开版本日志。

每个正式版本按日期倒序记录，**简体中文与 English 均须完整对应**。后续版本以用户感知为主，按实际内容选用 **新增 / Added**、**优化 /
Improved**、**修复 / Fixed**、**移除 / Removed**、**上游依赖更新 / Upstream dependency
updates**；省略空分类，必要时补充简明兼容性说明。条目标题单独加粗成行，不加冒号，详细描述另起缩进段落；
同一范围尽量沿用条目标题，依赖升级尽量按单一依赖分别记录旧版本 → 新版本。不按 Build 逐条记录，不收录失败实验，也不将未发布候选写作已发布版本。

## [1.2.4] - 2027-01-01

### 简体中文

本次更新汇总 **1.2.3 → 1.2.4** 的正式版本变化。

#### 优化

- **界面与交互**

  优化滑动条及颜色选择器的触控，保留点击取值与拖动滑块或取色圆点调节，减少滚动和切换页面时的误触。
- **软件更新**

  统一使用正式版静态更新信息，移除旧版 GitHub API 查询逻辑。

  获取下载状态失败时可重新查询，无需重复下载。
- **内部实现**

  清理无用资源，完善 CI 变更范围判断及安装包签名校验。

  优化正式版构建、发布及更新信息维护流程。

#### 修复

- 修复快速切换页面时导航项偶现无响应及旧页面输入焦点残留的问题。
- 修复在全色调节中选择色板右侧红色时，取色圆点偶现跳至左侧的问题。
- 修复取消或重试下载时可能误删已完成安装包的问题。
- 修复 Xposed 服务查询异常时可能导致应用退出的问题。

#### 版本说明

2027 新年快乐！感谢一路以来的支持，愿新的一年诸事顺遂、平安喜乐。

### English

This release summarizes the user-facing changes from **1.2.3 to 1.2.4**.

#### Improved

- **Interface and interactions**

  Refine slider and color picker gestures, retaining tap selection and thumb
  or cursor dragging while reducing accidental adjustments during page gestures.
- **Software updates**

  Use stable release metadata exclusively and retire legacy GitHub API lookup.

  Retry unavailable download status without starting another download.
- **Internal implementation**

  Remove unused resources and improve CI change-scope detection and APK
  signature verification.

  Streamline stable builds, publication and update metadata maintenance.

#### Fixed

- Fix occasional unresponsive navigation and lingering input focus during
  rapid page switching.
- Fix the occasional jump of the color picker cursor to the left when
  selecting red at the right edge of the color field.
- Fix possible deletion of a completed APK when canceling or retrying a download.
- Fix possible app crashes when querying the Xposed service fails.

#### Version notes

Happy New Year 2027! Thank you for your continued support. Wishing you a
peaceful, joyful and fulfilling year ahead.

## [1.2.3] - 2026-12-30

### 简体中文

本次更新汇总 **1.2.2 → 1.2.3** 的正式版本变化。

#### 新增

- **布局可视化**

  为内容布局、单卡及双卡信号点排列提供静态图示，便于比较显示效果。

#### 优化

- **功能设置**

  重新组织功能页及搜索结果，优先展示内容布局和尺寸与位置设置。

  调整单卡信号排列、双卡开关及双卡信号排列的顺序。
- **电量数字居中**

  移动网络制式上下偏移默认设为 +3，并同步更新图示，保留已有配置。
- **软件更新**

  改用正式版静态更新信息，统一获取版本及历史日志，减少 GitHub API 限额影响。

  改进更新日志的分段与层级间距。

  检查更新时仅显示当前版本，获取失败时显示上次检查结果。
- **界面与交互**

  统一玻璃轮廓与圆角，优化悬浮导航按钮进出动画及触控。

  改善横屏及宽屏下侧边导航和搜索布局。

  优化搜索材质、顶栏渐进模糊及底部弹层样式，调整渐进模糊设置图标。

  优化原生圆角轮廓的绘制。
- **引导与关于**

  明确首次使用的重要提示，统一帮助弹窗标题。

  校正第三方依赖的分类、版本、许可及来源。
- **内部实现**

  精简重复实现及内部命名，统一诊断字段。

  完善构建及安装包身份校验。

#### 修复

- 修复下拉控制中心时归元图标偶现闪烁，以及收起后按住屏幕时图标偶现消失的问题。
- 修复筛选、界面重建或字体能力尚未就绪时数值弹窗可能丢失输入内容的问题。
- 修复部分菜单退场期间的触控阻塞及快速开关菜单时的异常。
- 修复弹窗打开时内容短暂显示异常，以及关闭未聚焦弹窗时键盘意外收起的问题。
- 修复系统返回手势中断时的过渡异常。

#### 上游依赖更新

- **MIUIX**

  `0.9.5-07186eb1-SNAPSHOT` → `0.9.5-rc08`

#### 版本说明

本版采用 MIUIX RC08，包含此前骁龙 8 至尊版设备 Vulkan 闪退问题的上游修复，已在小米 15 Pro 上通过测试。若遇到闪退，请反馈设备型号及系统版本。

### English

This release summarizes the user-facing changes from **1.2.2 to 1.2.3**.

#### Added

- **Visual layout choices**

  Provide static illustrations for content layouts and single- and dual-SIM
  signal-dot arrangements.

#### Improved

- **Feature settings**

  Reorganize the feature page and search results, prioritizing content layout
  and size and position settings.

  Adjust the order of single-SIM arrangement, the dual-SIM toggle and
  dual-SIM arrangement.
- **Battery-centered layout**

  Default the mobile network type's vertical offset to +3 and update its
  illustration, retaining existing settings.
- **Software updates**

  Use static stable release metadata to retrieve version information and
  historical notes together, reducing the impact of GitHub API rate limits.

  Improve paragraph and section spacing within release notes.

  While checking for updates, show only the installed version; display the
  previous check result if the request fails.
- **Interface and interactions**

  Unify Glass contours and corners and refine floating navigation action
  transitions and touch behavior.

  Improve side navigation and search layout in landscape and wide windows.

  Refine search materials, progressive app-bar blur and bottom sheet styling,
  and adjust the progressive blur setting icon.

  Optimize native rounded-contour rendering.
- **Onboarding and About**

  Clarify important first-run notices and unify help-popup headings.

  Correct dependency categories, versions, licenses and sources.
- **Internal implementation**

  Simplify redundant code and internal names and unify diagnostic fields.

  Strengthen build and APK identity verification.

#### Fixed

- Fix occasional indicator flicker when opening Control Center and
  disappearance when holding the screen after closing it.
- Fix possible loss of numeric input during filtering, activity recreation or
  temporarily pending font capability.
- Fix blocked touches during certain menu exits and issues when opening or
  closing menus rapidly.
- Fix briefly incorrect content when opening popups and unintended keyboard
  dismissal when closing an unfocused dialog.
- Fix transition issues when system back gestures are interrupted.

#### Upstream dependency updates

- **MIUIX**

  `0.9.5-07186eb1-SNAPSHOT` → `0.9.5-rc08`

#### Version notes

This release uses MIUIX RC08, which includes an upstream fix for the previously
reported Vulkan crash on Snapdragon 8 Elite devices, and has passed testing on
Xiaomi 15 Pro. If a crash occurs, please report the device model and OS version.

## [1.2.2] - 2026-12-26

### 简体中文

本次更新汇总 **1.2.1 → 1.2.2** 的正式版本变化。

#### 新增

- **更新日志**

  跨版本更新时按分类整合日志，合并同名条目及明确连续的依赖升级，保留不同变更内容。

#### 优化

- **软件更新**

  统一更新日志排版，提供「稍后再说」操作。
- **隐私政策**

  补充历史更新日志的联网用途说明。

### English

This release summarizes the user-facing changes from **1.2.1 to 1.2.2**.

#### Added

- **Release notes**

  Group notes by category across versions, merge matching titles and
  unambiguous dependency transitions, and preserve distinct changes.

#### Improved

- **Software updates**

  Unify release note formatting and provide a Later action.
- **Privacy Policy**

  Clarify network use for retrieving historical release notes.

## [1.2.1] - 2026-12-26

### 简体中文

本次更新汇总 **1.2.0 → 1.2.1** 的正式版本变化。

#### 新增

- **软件更新**

  支持手动及自动检查正式版本，获取对应语言的更新日志，自动检查默认关闭。
- **应用内更新**

  支持下载安装包、进度显示、断点续传、完整性校验及安装包复用，提供异常提示与重试机制，可直接调起系统安装界面。

#### 优化

- **字体家族**

  在电量数字和移动网络制式的字体选项中显示实际字体名称。
- **运行诊断**

  细化外观设置变更记录，减少冗余日志，提升诊断信息的可读性。
- **引导与协议**

  优化首次使用引导、使用条款及隐私政策，明确应用联网仅用于正式版本更新服务。
- **内部实现**

  精简冗余实现，优化图标读取、应用入口及导航交互逻辑，降低维护复杂度。

#### 修复

- 修复部分玻璃底部弹层回弹时点击遮罩导致退场动画中断的问题。

#### 上游依赖更新

- **MIUIX**

  `0.9.5-7073c7f3-SNAPSHOT` → `0.9.5-07186eb1-SNAPSHOT`

### English

This release summarizes the user-facing changes from **1.2.0 to 1.2.1**.

#### Added

- **Software updates**

  Check for stable releases manually or automatically and view localized release
  notes. Automatic checks are disabled by default.
- **In-app updates**

  Download APKs with progress tracking, interrupted download recovery, integrity
  verification and reuse, with appropriate error notices and retry options. Open
  the Android system installer directly.

#### Improved

- **Font families**

  Display actual font names in the battery digit and mobile network type font
  options.
- **Runtime diagnostics**

  Record appearance changes in greater detail, reduce redundant logs and improve
  diagnostic readability.
- **Onboarding and agreements**

  Refine onboarding, the Terms of Use and the Privacy Policy, clarifying that
  network access is limited to stable release updates.
- **Internal implementation**

  Simplify redundant code and refine icon reads, app entry and navigation logic
  to reduce maintenance complexity.

#### Fixed

- Fix interrupted exit animations when tapping the scrim while certain Glass
  bottom sheets rebound.

#### Upstream dependency updates

- **MIUIX**

  `0.9.5-7073c7f3-SNAPSHOT` → `0.9.5-07186eb1-SNAPSHOT`

## [1.2.0] - 2026-12-25

### 简体中文

本次更新汇总 **1.1.0 → 1.2.0** 的正式版本变化。

#### 新增

- **Wi-Fi 标准标识：** 可选择关闭、跟随系统或始终显示，单独调节标识大小和字重。默认关闭，仅在能获取有效的 Wi-Fi 4 至 7 标识时显示。
- **VPN 网络颜色：** 可为 VPN 开启时的 Wi-Fi 图标和移动网络制式指定共用颜色，默认沿用常规配色。
- **字体与字重方案：** 电量数字和移动网络制式支持跟随系统或选择设备可用的字体家族。字重支持自动匹配、可变轴覆盖、可变轴设置和字体匹配，
  按字体能力提供连续范围或可选档位。
- **顶部充电图标位置：** 显示电量数字时，可将充电图标放在数字左侧或右侧。
- **性能诊断：** 支持亮屏静置、控制中心交互和自由复现，可查看模块活动、处理与绘制耗时，以及 SystemUI 的 CPU 时间、内存和线程数。
  自由复现时可切换应用，并可选用 Perfetto 采集系统调度和帧时间线，辅助卡顿分析。
- **测试记录：** 可在本机筛选、查看、对比和删除性能测试记录，查看各轮结果及测试环境变化，导出或分享报告。测试条件不一致时会提示可比性限制。
- **宽屏适配：** 根据可用窗口尺寸自适应切换底部导航栏和侧边导航栏，适配横屏及宽屏使用场景。

#### 优化

- **预览沙盒：** 从首页卡片展开进入，可直接输入电量百分比，模拟 VPN、Wi-Fi 标准、计费 Wi-Fi、双 Wi-Fi / MLO 及其组合，
  预览单卡、双卡与飞行模式下的显示效果。
- **信号点位置：** 将弧形、横向信号点的上下偏移合并为当前布局下的统一调节项，双侧分布保持固定位置。切换布局或恢复旧配置时保留可调位置设置。
- **动态配色：** 支持跟随系统，或以系统主题色、预设颜色生成配色。先选配色风格，再选择该风格支持的色彩规范，CMF 风格使用 2026 规范。
- **导航与交互：** 统一悬浮导航栏的文字标签设置，升级时沿用原界面风格的选择。优化液态玻璃滑动、松手回弹、触控区域和样式预览，悬浮底栏间距适配屏幕圆角；扩展触控区避开系统占用区域，避免导航按钮进出动画期间的误触。
- **界面与滚动：** 更新 MIUIX 玻璃材质、图标、搜索框、菜单和弹层。顶栏渐进模糊延伸至可滚动的底部弹层，优化页面回弹、菜单定位和列表滚动条的稳定性。
- **电量配色：** 调整配色卡片、分页指示和自定义样式菜单，改善二级取色弹层的背景与滚动体验。
- **诊断与调试：** 集中提供运行诊断、性能诊断和首次使用引导入口。优化日志摘要、展开详情、刷新和清空提示，明确标示读取不完整或导出时省略的日志。
  详细诊断报告增加当前会话的处理耗时统计。
- **引导与设置：** 可就地查看权限用途和授权说明，重新查看引导不会重置完成状态。优化数值输入与范围提示，更新配置备份与恢复、隐私政策和使用条款说明。
- **状态栏显示：** 优化图标随相邻系统图标移动的动画，减少重复信号、电量状态更新带来的计算和重绘。
- **内部实现：** 整理状态栏渲染、原生状态读取、配置管理和诊断模块，减少重复实现，完善异常状态下的原生显示回退。

#### 修复

- 修复进入最近任务后其他状态栏图标已隐藏、归元图标仍单独显示的问题。
- 修复横屏下首次展开控制中心、切换屏幕方向或热重载时，归元图标与系统图标交接异常的问题。改善关闭模块后系统图标的恢复。
- 针对 HyperOS 4.0.100 系列调整移动信号读取，覆盖单卡、双卡分栏和系统新增的双卡堆叠样式，保留旧版适配。该系列尚未经维护者实机验证。
- 修复连续拖动字重等外观滑块时，运行诊断反复记录“外观设置已更新”的问题。
- 修复清空偏好设置后，系统设置中的归元入口状态可能未同步更新的问题。

#### 移除

- 移除 OS3 / OS4 界面风格切换，统一使用当前 MIUIX 界面。标准、模糊、柔光玻璃和液态玻璃导航样式仍可选择。

#### 上游依赖更新

- **MIUIX：** `0.9.4-45645854-SNAPSHOT` → `0.9.5-7073c7f3-SNAPSHOT`，采用上游 Glass、
  Material 和可变符号图标组件。
- **AndroidX Core / Activity Compose：** `1.19.1` → `1.20.0` / `1.13.0` →
  `1.13.1`。
- **Kotlin Compose / Serialization 插件：** `2.4.21` → `2.5.0`。
  **kotlinx.serialization Core：** `1.12.0` → `1.13.0`。
- **Gradle Wrapper / Android Gradle Plugin：** `9.9.0` → `9.9.4` / `9.5.1` →
  `9.5.3`，编译 SDK 由 `37.0` 更新至 `37.2`。
- **GitHub Actions setup-java / Gradle Actions：** `6.2.0` → `6.3.0` / `6.4.1` →
  `6.5.0`。

**兼容性：** 最低安装要求由 Android 13（API 33）提高至 **Android 16（API 36）**。继续面向
**Xiaomi HyperOS 4** 与兼容 **Modern Xposed API 102** 的 LSPosed 环境。日常图标功能无需额外向归元授予
Root。读取 SystemUI 资源和采集系统追踪需要 Root，追踪文件可能包含其他应用的活动信息，分享前请检查。

### English

This release summarizes the user-facing changes from **1.1.0 to 1.2.0**.

#### Added

- **Wi-Fi generation indicator:** Choose Off, Follow system or Always show, with
  separate size and weight controls. Off by default. Even in Always show mode, a
  valid Wi-Fi generation (4–7) is required.
- **VPN network color:** Choose a shared color for the Wi-Fi icon and mobile
  network type while a VPN is active. Regular colors remain the default.
- **Fonts and weight controls:** Follow the system or choose a font family
  available on the device for battery digits and mobile network type. Automatic
  selection, variation axis override, variation settings and typeface matching
  offer continuous ranges or discrete weights where supported.
- **Top charging icon position:** Place the charging icon to the left or right
  of the battery digits when the number is visible.
- **Performance diagnostics:** Test screen-on idle, Control Center interactions
  and manual reproduction. Inspect module activity, processing and drawing
  times, and SystemUI CPU time, memory and thread count. Switch apps during
  manual reproduction and optionally use Perfetto to capture system scheduling
  events and frame timelines for jank analysis.
- **Test history:** Filter, inspect, compare and delete local records, review
  individual rounds and environmental changes, and export or share reports.
  Results flag differences that limit comparisons.
- **Wide-screen adaptation:** Switch between bottom and side navigation based on
  available window dimensions for landscape and wide screens.

#### Improved

- **Preview Sandbox:** Expand the Home card to enter, type a battery percentage
  directly and simulate VPN, Wi-Fi generations, metered networks, dual Wi-Fi /
  MLO and combinations of these states. Preview single SIM, dual SIM and
  airplane mode.
- **Signal dot positioning:** A single vertical offset control per layout now
  covers curved and horizontal dots. Two-sided dots stay fixed. Movable offsets
  are retained across layout changes and legacy configuration restores.
- **Dynamic color:** Follow the system or generate a palette from the system
  theme color or a preset. Choose a style first, then a compatible color
  specification. CMF uses the 2026 specification.
- **Navigation and gestures:** All floating navigation styles share one label
  preference, inherited from the previously active interface on upgrade. Refined
  Liquid Glass dragging, release motion, touch areas and previews; floating
  bottom navigation spacing adapts to screen corners. Extended touch areas avoid
  system-occupied regions and unintended selection while trailing actions enter
  or exit.
- **Interface and scrolling:** Updated MIUIX glass surfaces, icons, search
  fields, menus and overlays. Progressive header blur now extends to scrollable
  bottom sheets. Refined overscroll, popup positioning and list scrollbar
  stability.
- **Battery colors:** Refined scheme cards, page indicators and custom scheme
  menus, with more consistent backgrounds and scrolling in nested color pickers.
- **Diagnostics and debugging:** Access runtime diagnostics, performance
  diagnostics and onboarding in one place. Improved log summaries, expanded
  details, refresh and clear feedback, and notices for incomplete reads or
  entries omitted from exports. Detailed reports include processing latency
  statistics for the current session.
- **Onboarding and settings:** View permission explanations in place and revisit
  onboarding without resetting completion. Improved numeric entry, range hints
  and configuration backup and restore. Updated the privacy policy and terms of
  use.
- **Status bar:** Icons move more consistently with neighboring system icons.
  Repeated signal and battery updates require less processing and fewer redraws.
- **Internal implementation:** Refined status-bar rendering, native state
  reading, configuration management and diagnostics to reduce duplicate
  implementations and improve native fallback in exceptional states.

#### Fixed

- Fixed the Guiyuan icon remaining visible on its own when other status icons
  disappear in Recents.
- Fixed handoff issues between Guiyuan and system icons on first opening Control
  Center in landscape, rotating the screen or using Hot Reload. Improved system
  icon restoration when disabling the module.
- Adapted mobile signal reading to HyperOS 4.0.100 for single SIM and separate
  or stacked dual-SIM bars while retaining earlier system support. The
  maintainer has not verified this series on a device.
- Fixed repeated appearance update logs while dragging continuous controls such
  as font weight.
- Fixed the Guiyuan entry in system Settings sometimes retaining its previous
  state after preferences were cleared.

#### Removed

- Removed the OS3 / OS4 interface selector in favor of a unified MIUIX
  interface. Standard, Blur, Soft Glass and Liquid Glass navigation styles
  remain available.

#### Upstream dependency updates

- **MIUIX:** `0.9.4-45645854-SNAPSHOT` → `0.9.5-7073c7f3-SNAPSHOT`, with
  upstream Glass, Material and variable symbol icons.
- **AndroidX Core / Activity Compose:** `1.19.1` → `1.20.0` / `1.13.0` →
  `1.13.1`.
- **Kotlin Compose / Serialization plugins:** `2.4.21` → `2.5.0`.
  **kotlinx.serialization Core:** `1.12.0` → `1.13.0`.
- **Gradle Wrapper / Android Gradle Plugin:** `9.9.0` → `9.9.4` / `9.5.1` →
  `9.5.3`. Compile SDK updated from `37.0` to `37.2`.
- **GitHub Actions setup-java / Gradle Actions:** `6.2.0` → `6.3.0` / `6.4.1` →
  `6.5.0`.

**Compatibility:** The minimum Android version rises from Android 13 (API 33) to
**Android 16 (API 36)**. Guiyuan continues to target **Xiaomi HyperOS 4** with
an LSPosed environment compatible with **Modern Xposed API 102**. Everyday icon
functionality does not require an additional Root grant to Guiyuan. SystemUI
resource readings and system tracing require Root. Review traces before sharing
as they may include other apps’ activity.

## [1.1.0] - 2026-11-09

### 简体中文

本次更新汇总 **1.0.0 → 1.1.0** 的正式版本变化。

#### 新增

- **信号强度居中布局：** 可将移动信号点放在图标中央、网络制式置于下方，支持单卡与双卡场景。
- **双卡双侧分布：** 新增两侧排列的信号点样式，保留原有弧形、横向分布；首次启用双卡布局时默认使用双侧分布。
- **底部状态图标：** 网络上/下行指示器和充电闪电可显示在信号点底部，支持大小与位置调整；同时存在时优先显示充电闪电。
- **网络活动显示选项：** 新增“空闲时隐藏网络活动指示器”开关，默认关闭，支持在预览沙盒中查看效果。
- **顶栏渐进模糊：** 新增默认开启的独立开关，适配 OS3/OS4 界面风格及预览沙盒顶栏。
- **电量环动态避让：** 新增随信号点位置和大小变化的开口方式，同时保留固定开口选项。
- **正式版详细诊断：** Release 与 Canary 均可按需开启详细日志，日常默认保持普通诊断级别。

#### 优化

- **布局与配置记忆：** 各布局、单排及双排信号点分别记忆样式、大小和偏移，切换后不再相互覆盖。
- **图标与过渡动画：** 优化双卡信号点间距、电量环避让，以及展开控制中心时的图标收拢与恢复效果。
- **HyperOS 4 界面：** 按 MIUIX 上游规范更新 Glass 材质、菜单、弹层、导航胶囊、图标和屏幕挖孔适配。
- **预览沙盒：** 优化顶栏、小栏、渐进模糊与滚动交互，改善返回顶部时的阴影状态。
- **关于页：** 优化动态背景与滚动效果，随页面可见状态和主题变化正确管理动画。
- **设置与诊断：** 优化中英文搜索、配色设置、日志列表与详情展示，以及配置备份和恢复体验。
- **使用说明：** 完善中英文隐私政策、使用条款、第三方依赖说明和问题反馈模板。

#### 修复

- 修复部分机型电量百分比及充电状态更新不及时的问题。
- 修复部分双卡场景信号点缺失，以及 SIM2 作为上网卡时网络活动指示器显示异常的问题。
- 改善 VPN 开关及 Wi-Fi/蜂窝网络切换时网络活动指示器的异常隐藏、显示与空白占位。
- 修复飞行模式退出及热重载过程中可能短暂显示旧网络状态的问题。
- 修复部分场景下状态栏图标深浅色反转延迟或颜色不一致的问题。
- 修复电量配色二级弹层退出时偶发闪烁，以及菜单返回、退场过程中的交互异常。
- 修复关于页滚动后顶部图形遮挡内容、返回顶部后阴影残留等界面问题。
- 修复旧版双卡配置恢复后覆盖当前布局设置的部分兼容问题。
- 修复首次使用引导中权限状态尚未确认时错误显示警告图标的问题。

#### 移除

- 移除不再使用的本地 Glass 图标替代资源，改用匹配当前 MIUIX 版本的官方图标。
- 停用历史 IT 内测构建渠道；正式版与 Canary 沿用现有发布方式。

#### 上游依赖更新

- **MIUIX：** `0.9.4-8972f941-SNAPSHOT` → `0.9.4-45645854-SNAPSHOT`，同步更新 Glass
  组件和官方图标资源。
- **Gradle Wrapper：** `9.8.2` → `9.9.0`。
- **Android Gradle Plugin：** `9.5.0` → `9.5.1`。
- **GitHub Actions setup-java：** `6.1.0` → `6.2.0`。

**兼容性：** 继续面向 **Xiaomi HyperOS 4** 与兼容 **Modern Xposed API 102** 的 LSPosed
环境。OS3/OS4 是应用内界面风格选项，不代表支持在 HyperOS 3 系统运行。libxposed API/Service 版本保持
`102.0.0`。

### English

This release summarizes the user-facing changes from **1.0.0 to 1.1.0**.

#### Added

- **Centered cellular signal layout:** place cellular signal dots in the center
  with the network type below, supporting single- and dual-SIM presentations.
- **Two-sided dual-SIM layout:** adds a two-sided signal-dot arrangement
  alongside curved and horizontal styles, and uses it by default when first
  enabling a dual-SIM layout.
- **Bottom status icons:** place native network upload/download indicators or
  the charging bolt below the signal dots, with size and position controls;
  charging takes priority when both apply.
- **Network activity option:** optionally hide the activity indicator when idle
  (off by default), with Preview Sandbox support.
- **Progressive top-bar blur:** an on-by-default switch for the supported
  OS3/OS4 visual styles and Preview Sandbox top bar.
- **Adaptive battery-ring opening:** an opening that follows signal-dot
  placement and size, while retaining the fixed-opening alternative.
- **Detailed diagnostics in Release:** opt in to detailed logs in Release or
  Canary; regular diagnostics remain the default.

#### Improved

- **Layout preferences:** keep signal-dot style, size and offsets separately for
  layouts and single-/dual-row modes.
- **Visual layout and transitions:** refine dual-SIM spacing, ring clearance and
  signal-dot transitions when entering or leaving Control Center.
- **HyperOS 4 interface:** align Glass materials, menus, sheets, navigation
  capsules, icons and display cutouts with upstream MIUIX conventions.
- **Preview Sandbox:** improve top-bar, dock, progressive blur and scrolling
  behavior, including scroll-to-top shadow handling.
- **About screen:** refine the animated background and scrolling, respecting
  visibility and theme changes.
- **Settings and diagnostics:** improve bilingual search, battery color
  controls, log lists and details, backup and restore.
- **User information:** update bilingual privacy and terms documents,
  third-party notices and issue-report templates.

#### Fixed

- Battery percentage or charging state not refreshing promptly on some devices.
- Missing signal dots on some dual-SIM hosts, and incorrect network activity
  when SIM2 is the default data SIM.
- Abnormal activity-indicator visibility and empty space during VPN and
  Wi-Fi/cellular transitions.
- Stale network state briefly appearing after airplane-mode transitions or Hot
  Reload.
- Delayed or inconsistent light/dark icon tint on some screens.
- Occasional flashing when dismissing nested battery-color sheets, plus menu
  Back/exit interaction issues.
- About-screen header covering content after scrolling and lingering shadow
  after scroll-to-top.
- Legacy dual-SIM settings sometimes overriding newer per-layout preferences
  after restore.
- Premature warning icons for permissions not yet resolved in first-run setup.

#### Removed

- Unused local Glass icon substitutes, in favor of official icons matching the
  pinned MIUIX revision.
- Retired historical IT internal-test build channel; Release and Canary use the
  established distribution paths.

#### Upstream dependency updates

- **MIUIX:** `0.9.4-8972f941-SNAPSHOT` → `0.9.4-45645854-SNAPSHOT`, including
  refreshed Glass components and official icons.
- **Gradle Wrapper:** `9.8.2` → `9.9.0`.
- **Android Gradle Plugin:** `9.5.0` → `9.5.1`.
- **GitHub Actions setup-java:** `6.1.0` → `6.2.0`.

**Compatibility:** Guiyuan continues to target **Xiaomi HyperOS 4** with an
LSPosed environment compatible with **Modern Xposed API 102**. OS3/OS4 are
in-app visual styles, not HyperOS 3 runtime support. libxposed API/Service
remains at `102.0.0`.

## [1.0.0] - 2026-11-02

### English

#### Features

- **Unified status indicator:** combines battery, cellular and Wi-Fi information
  in one compact icon, with battery-centered and network-centered layouts and
  configurable colors, size, position and font weight.
- **SIM and network states:** supports single SIM, conditional dual-SIM and
  optional dual-row signals when native subscription identities are verified,
  including Wi-Fi, hotspot, airplane mode and no-SIM conditions.
- **Native-aware scenes:** presents the combined indicator on verified Home,
  Keyguard and AOD surfaces. Control Center handoffs follow native SystemUI
  presentation and transitions; fully expanded Control Center remains
  SystemUI-owned.
- **Settings and live preview:** offers MIUIX-style settings, feature search, a
  preview sandbox, battery color schemes and customizable floating navigation.
- **Configuration and maintenance:** supports settings backup/restore, on-demand
  diagnostics and log export, plus API 102 Hot Reload in compatible framework
  environments.
- **First-run guide:** covers language selection, scope and permission guidance,
  Terms of Use and Privacy Policy acknowledgment. Root is optional for ordinary
  settings and requested only for relevant diagnostic or system-maintenance
  actions.

#### Improvements

- Supports light and dark themes, theme-based colors and selectable OS3/OS4
  **visual styles**, with source-qualified MIUIX glass integration for HyperOS
  4.
- Preserves native SystemUI presentation where host icons, SIM identities or
  layout contracts cannot be established reliably, rather than forcing an unsafe
  replacement.

#### Compatibility

- **Officially supports Xiaomi HyperOS 4**, with an LSPosed environment
  compatible with Modern Xposed API 102. The OS3 visual style does **not** imply
  HyperOS 3 runtime support.
- The device-tested baseline is **Xiaomi 15 Pro**, HyperOS `4.0.0.19.XOBCNXM`,
  SystemUI `17.03.260226.r`. Other HyperOS 4 devices, system builds, third-party
  fonts and framework combinations are not all individually certified.

### 简体中文

#### 新功能

- **一体化状态栏显示**：将电量、移动网络和 Wi-Fi 信息组合为紧凑的图标，提供电量居中和网络居中等布局，以及颜色、尺寸、位置、字重等外观设置。
- **多卡与网络状态**：在能够确认系统数据和卡槽身份时支持单卡、双卡及可选双排信号样式，并处理 Wi-Fi、热点、飞行模式、无 SIM 卡等状态。
- **多场景适配**：在已验证的桌面状态栏、锁屏与息屏场景显示归元图标；控制中心展开时遵循系统原生图标及过渡逻辑，完整展开的控制中心由 SystemUI
  管理。
- **设置与实时预览**：提供 MIUIX 风格的设置、功能搜索、预览沙盒、电池配色方案，以及可自定义的浮动导航。
- **配置与维护**：支持配置备份与恢复、按需诊断和日志导出，并在兼容的框架环境中提供 API 102 热重载。
- **首次使用引导**：提供语言选择、作用域及权限说明、使用条款和隐私政策确认；日常设置不强制要求 Root，特定诊断与系统维护操作按需授权。

#### 体验优化

- 界面支持深浅色、主题配色，以及可选的 OS3/OS4 **视觉风格**；HyperOS 4 相关玻璃控件采用项目已验证的 MIUIX 适配。
- 对无法可靠识别的原生图标、卡槽或宿主布局，尽可能保持 SystemUI 原生显示，而不是强制接管。

#### 兼容性说明

- **正式支持 Xiaomi HyperOS 4**，需要兼容 Modern Xposed API 102 的 LSPosed 环境；应用内的 OS3
  视觉风格不代表支持 HyperOS 3。
- 已实机验证的基线为 **Xiaomi 15 Pro**、HyperOS `4.0.0.19.XOBCNXM`、SystemUI
  `17.03.260226.r`。其他 HyperOS 4 机型、系统版本、第三方字体和框架组合未全部独立验证。
