# Privacy Policy / 隐私政策

[Terms of Use / 使用条款](TERMS.md)

Last updated / 最后更新: **2026-12-26**

## English

This policy explains how Guiyuan handles information during local operation,
updates, diagnostics, performance tests, storage and sharing. Guiyuan is an
independent open-source project maintained by the maintainers listed in its
GitHub repository.

### Article 1 — Local preferences and runtime data

Guiyuan processes battery, network and related SystemUI states on-device to
display indicators, and stores appearance, language, launcher icon and
diagnostic preferences locally. There are no user accounts, and Android
automatic app backup is disabled.

Internet access is limited to checking the latest official GitHub release,
retrieving relevant official release notes, and downloading APKs at your request.
Automatic checks are off by default and run upon entering the foreground,
normally at least 24 hours after
the last actual check, subject to GitHub rate limits and without background
polling. Android DownloadManager may continue downloads after you leave the
app. Guiyuan does not automatically download or install updates.

GitHub receives ordinary connection information such as your IP address.
Guiyuan does not upload device identifiers, settings, runtime data, reports or
trace files.

### Article 2 — Permissions and system access

SystemUI scope is authorized through the module manager, separately from
Android app permissions and Root authorization. You can adjust or disable it.
Initial setup and indicator display require no Root access.

Root is used to read diagnostics and system resource data, start and stop
Perfetto tracing, and restart user-selected scoped processes. The first-run
Permissions page checks Root status, and performance test preparation checks
resource access and module connectivity; these checks may prompt for
authorization. Opening diagnostics may read logs. Tests, restarts, exports,
sharing, backup and restore are user-initiated.

In-app installation requires Android permission to install from this source and
user confirmation in the system installer. Guiyuan verifies APK size, SHA-256,
package name, version and signing identity, then grants read access to a
verified private copy for installation without Root or silent installation.

### Article 3 — Diagnostics, performance testing and reports

Runtime diagnostics read module logs using Root and filter Android system logs
when necessary. System logs may contain other apps' records; the diagnostic
view and reports use only filtered records. Reports may include device model,
software versions, environment, runtime state and logs.

Performance tests measure SystemUI CPU, resident memory and thread counts using
read-only Root commands. They record available device model, software versions,
test times, charging, temperature, power mode, orientation, brightness, a
configuration fingerprint, module activity counts and timings. Routine sampling
does not continuously record gestures or screen contents.

Free reproduction uses a foreground service to continue sampling when Guiyuan
is not visible, ending when the test ends. Optional Perfetto tracing starts
temporarily and stops when the test ends. Raw traces may record system and
other-app thread scheduling, frame activity and runtime information, and
tracing adds collection overhead.

### Article 4 — Storage, backup, and deletion

Settings are stored privately until changed, app data is cleared or the app is
uninstalled. Backup and restore use the Android document picker. Temporary
files are cleaned up after use or handled when the relevant operation next
runs.

Clearing runtime logs excludes earlier records from diagnostics and future
reports, without deleting framework or Android logs. Report sharing may create
attachments in Download/Guiyuan. On the next successful share of the same kind,
Guiyuan attempts to remove attachments older than 24 hours and retain at most
three. Legacy ordinary reports and explicit exports are excluded.

Performance history is private, with limits of 100 records and 4 MiB. Older
records are removed as needed; an individual record exceeding capacity cannot
be saved. Deleting or clearing records attempts to remove unreferenced
automatic trace files.

Automatic Perfetto traces are saved in Download/Guiyuan, linked to test
records, without age-based expiry. On history access, test completion or record
deletion, Guiyuan checks ownership, path, exact name and metadata. Limits are
20 owned files and 1 GiB; older records and traces may be evicted together.
Files of uncertain ownership are left untouched, failed cleanup can be retried,
and explicit exports and user copies are excluded.

Update preferences, check and retry times, notified release identity, recent
public release notes and validated APK metadata, download task ID and save
path are stored locally. Downloaded APKs remain in Download/Guiyuan; cancellation
attempts to remove the corresponding incomplete file. The private verification
copy is cached. Shared files may remain after clearing app data or
uninstalling.

### Article 5 — Sharing and third-party platforms

User-initiated exports, sharing or feedback through services such as GitHub
transfer information to the chosen destination or recipient. Review reports,
configuration files and traces for sensitive information before sharing.
Recipients manage their copies.

Independent data handling by Android, module frameworks, Root managers, device
manufacturers and third-party services is governed by their respective privacy
policies.

### Article 6 — Your choices and security considerations

You can change or restore settings, disable module scope, revoke Root
authorization, stop tests, choose whether to export or share files, turn off
automatic checks, check manually and revoke installation permission in Android
settings. Optional diagnostics and tracing are not needed for indicator
display; revoking permissions may disable related features.

You can view or delete app history, manage shared files in your file manager,
or clear app data and uninstall in Android settings. Revoking permissions does
not delete saved files; shared files are subject to Android storage controls.

Where provided by applicable law, you may use the contact channel to exercise
rights of access, copies, correction, deletion and withdrawal of consent.
Withdrawal does not affect prior lawful consent-based processing. Data stored
solely on your device is generally managed by you; contact the recipient about
information submitted to third parties.

### Article 7 — Updates and contact

For privacy inquiries, complaints or rights requests, contact the project at
<https://github.com/CHS-Haple/Guiyuan/issues>. Issues are public; request a
private contact method if needed, without posting personal information or
private logs. Report vulnerabilities privately according to SECURITY.md.
Material policy changes will be notified in the app, with renewed consent when
required by law.

---

## 简体中文

本政策说明归元（Guiyuan）应用及模块如何处理信息，包括软件更新、诊断、性能测试、保存与分享。归元为独立开源项目，
由项目 GitHub 仓库所列维护者维护。

### 第一条 本地设置和运行数据

归元在本机处理电量、网络连接等 SystemUI 状态以显示图标，并在本机保存外观、语言、桌面图标及诊断偏好等设置。归元不设用户账户，
且关闭 Android 自动应用备份。

联网仅用于检查 GitHub 最新正式版本、获取相关正式版本的更新日志，以及用户主动下载官方安装包。自动检查默认关闭；启用后在应用进入前台时检查，
通常距上次实际检查至少 24 小时，遵循 GitHub 限流规则，不在后台轮询。Android 下载管理器可在离开应用后继续下载。归元不自动下载或安装更新。

GitHub 会接收 IP 地址等正常连接信息。归元不主动上传设备标识、设置、运行数据、报告或追踪文件。

### 第二条 权限与系统访问

SystemUI 作用域通过模块管理器授权，与 Android 应用权限及 Root 授权相互独立。您可调整或停用作用域，
首次使用引导和图标显示无需 Root。

Root 用于读取诊断日志和系统资源数据、启停 Perfetto 追踪及重启用户选定的作用域进程。首次使用引导的权限页面会检测 Root，
性能测试准备页会检测资源访问和模块连接状态，可能触发授权提示。打开诊断页面可能读取日志。性能测试、进程重启、文件导出、分享、备份和恢复均由用户发起。

应用内安装更新需要 Android 允许此来源安装，并由用户在系统安装界面确认。归元校验安装包大小、SHA-256、软件包名、版本及签名，
再提供私有校验副本供安装器读取，不使用 Root 或静默安装。

### 第三条 诊断、性能测试与报告

运行诊断通过 Root 读取模块日志，必要时筛选 Android 系统日志。系统日志可能包含其他应用记录，诊断页面及报告仅使用筛选后的记录。
报告可能包含设备型号、软件版本、系统环境、运行状态及日志。

性能测试通过只读 Root 命令测量 SystemUI 的 CPU、驻留内存及线程数，
并记录可获得的设备型号、软件版本、测试时间、充电、温度、省电模式、屏幕方向、亮度、配置指纹及模块活动次数和耗时。常规采样不持续录制手势或屏幕内容。

自由复现测试期间使用前台服务，离开归元后仍可采集，测试结束即停止。启用可选 Perfetto 系统追踪后临时采集，结束时停止。
原始追踪可能记录系统及其他应用的线程调度、帧活动和相关运行信息，并增加采集开销。

### 第四条 保存、备份与清理

设置存于应用私有区域，通常保留至修改设置、清除应用数据或卸载应用。配置备份和恢复使用 Android 文件选择器。临时文件使用后清理，
异常遗留文件在相关功能再次运行时按管理规则处理。

清空运行日志仅排除清空前的诊断记录，不删除框架或 Android 原始日志。报告分享可能在 Download/Guiyuan 生成附件；
下次成功分享同类报告时尝试清理超过 24 小时的附件，并最多保留三份。旧版普通报告及主动导出的文件不参与自动清理。

性能测试历史存于应用私有区域，最多 100 条、总容量 4 MiB。超限时淘汰最旧记录，单条超过容量上限无法保存。
删除或清空记录时尝试清理不再被引用的自动追踪文件。

自动 Perfetto 文件保存在 Download/Guiyuan，与测试记录关联，不按时间过期。
在读取历史、完成测试或删除记录时核对文件归属、目录、名称及元数据，管理上限为 20 份、1 GiB，超限可能淘汰较早记录及追踪文件。
无法确认归属的文件不予清理，失败可重试；主动导出及其他用户副本不参与自动清理。

更新偏好、检查及重试时间、已提示版本、最近公开更新日志及经核验的安装包元数据、下载任务标识及保存路径均存于本机。
已下载的安装包保存在 Download/Guiyuan，取消下载时尝试清理对应未完成文件，私有校验副本存于应用缓存。清除应用数据或卸载后，
共享存储文件可能仍然存在。

### 第五条 分享与第三方平台

您主动导出、分享文件或向 GitHub 等平台提交反馈时，相关信息将传输至所选位置或接收方。请在分享报告、配置或追踪文件前检查敏感信息；接收方自行管理副本。

Android、模块框架、Root 管理器、设备厂商及第三方服务的独立数据处理适用各自的隐私政策。

### 第六条 您的选择与安全提示

您可以修改或恢复设置、停用模块作用域、撤销 Root 授权、停止测试、自主导出或分享文件、关闭自动检查更新、手动检查版本，
并在 Android 设置中撤销此来源的安装权限。不使用可选诊断及追踪功能不影响图标显示，撤销授权可能使对应功能不可用。

您可以查看或删除应用内历史记录，通过文件管理器管理共享文件，或在 Android 设置中清除应用数据及卸载。撤销授权不会删除已保存的文件；
共享文件受 Android 存储访问机制管理。

您可依法通过联系渠道行使查阅、复制、更正、删除个人信息及撤回同意等权利，撤回不影响此前基于同意的处理活动。仅保存在设备上的信息通常由您自行管理；
已提交至第三方平台的信息请联系相应接收方。

### 第七条 政策更新与联系

隐私咨询、投诉及权利请求请通过项目 Issues（<https://github.com/CHS-Haple/Guiyuan/issues>）联系维护者。
该渠道公开，如需非公开核验，请先提出联系请求，勿提交个人信息或私人日志。安全漏洞请按 SECURITY.md 私密报告。政策发生重要变更时将在应用内提示，
并在依法需要时重新取得同意。
