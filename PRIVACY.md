# Privacy Policy / 隐私政策

[Terms of Use / 使用条款](TERMS.md)

Last updated / 最后更新: **2026-12-26**

## English

This Privacy Policy applies to the Guiyuan app and module and explains how
information is handled during local operation, software updates, diagnostics,
performance testing, file storage and sharing. Guiyuan is an independent
open-source project maintained by the maintainers listed in its GitHub
repository.

### Article 1 — Local preferences and runtime data

Guiyuan processes battery, network connection and related SystemUI states on
your device to display status indicators. Appearance, language, launcher icon
and diagnostic preferences are stored in app-private storage. Guiyuan has no
user accounts and disables Android automatic app backup.

Internet access is limited to in-app software updates: retrieving the latest
official GitHub Release metadata and notes, and downloading an official APK at
your request. Manual and optional automatic checks are available. Automatic
checks are off by default and, when enabled, run upon entering the foreground,
normally at least 24 hours after the last actual check, subject to GitHub rate
limits, without background polling. Android DownloadManager handles downloads,
which may continue after you leave the app. Guiyuan does not automatically
download or install updates.

GitHub receives ordinary connection information such as your IP address.
Guiyuan does not upload device identifiers, user settings, runtime data,
diagnostic reports or trace files through its own network access.
User-initiated exports, sharing and feedback are described in Article 5.

### Article 2 — Permissions and system access

SystemUI scope is authorized through the module framework, separately from
Android app permissions and Root authorization. You can adjust or disable the
scope in the module manager. Initial setup and indicator display do not require
Root.

Guiyuan uses Root to read diagnostic logs and system resource data, start and
stop optional Perfetto tracing, and restart scoped processes selected by the
user. The first-run Permissions page checks Root status; performance test
preparation checks resource access and module connectivity. These checks may
trigger Root authorization prompts. Opening runtime diagnostics may read logs.
Performance tests, scoped process restarts, report exports and sharing, and
configuration backup and restore are user-initiated.

In-app update installation requires Android permission to install from this
source, followed by user confirmation in the system installer. Guiyuan verifies
the APK size, SHA-256, package name, version and signing identity, and provides
read access to a verified private copy through the Android installation flow.
Updates do not use Root or silent installation.

### Article 3 — Diagnostics, performance testing and reports

Runtime diagnostics use Root to read relevant LSPosed module logs and, when
necessary, read and filter Android system logs. System log access may encounter
other apps' records; only filtered records are used in the diagnostic view and
reports. Reports may contain device model, software versions, system
environment, runtime state and related logs.

Performance tests use read-only Root commands to identify the SystemUI process
and measure CPU, resident memory and thread counts. During a user-initiated
test, Guiyuan records available device model, software versions, test times,
environment observations (including charging, temperature, power mode,
orientation and brightness), a configuration fingerprint, and module activity
counts and timings. Routine sampling does not continuously record gestures or
screen contents.

Free reproduction uses a foreground service so sampling can continue when
Guiyuan is not visible, and stops sampling when the test ends. If system
tracing is enabled, Guiyuan temporarily starts and stops a Perfetto capture.
Raw traces may contain thread scheduling, frame activity and related
information about the system and other apps. System tracing adds collection
overhead.

### Article 4 — Storage, backup, and deletion

Settings are stored in app-private storage until changed, app data is cleared
or the app is uninstalled. Configuration backup and restore use the Android
document picker to select a file or destination. Temporary working files are
cleaned up after use or handled according to their cleanup rules when the
relevant operation next runs.

Clearing runtime logs excludes earlier records from the diagnostic view and
future reports without deleting the original logs retained by the framework or
Android. Report sharing may generate managed attachments in Download/Guiyuan.
On the next successful share of the same kind, Guiyuan attempts to remove
attachments older than 24 hours and retain at most three of that kind. Legacy
ordinary report files and explicit exports are excluded from automatic cleanup.

Performance results are automatically stored in app-private history, up to 100
records and a total of 4 MiB. The oldest records are removed as needed; an
individual record exceeding capacity cannot be saved. When you delete a record
or clear history, Guiyuan attempts to remove automatic trace files no longer
referenced by any record.

Automatic Perfetto traces are stored in Download/Guiyuan and linked to retained
test records, without an age-based expiry. On history access, test completion
or record deletion, Guiyuan reconciles traces against committed history,
retaining at most 20 owned files and 1 GiB in total. Older records and their
traces may be evicted together to meet these limits. Cleanup checks file
ownership, directory, exact generated name and current metadata. Files of
uncertain ownership are left untouched; failed cleanup can be retried.
Document-picker exports and other user copies are not automatically removed.

Update preferences, last check attempt and retry times, notified release
identity, the most recently retrieved public release notes, download task
identifier, public APK metadata and save path are stored locally. Completed
APKs are saved in Download/Guiyuan for you to manage. If you confirm
cancellation, Android DownloadManager attempts to remove the corresponding
incomplete download. The private verification copy is stored in the app cache.
Clearing app data or uninstalling may leave shared APKs, reports or trace files
that Guiyuan can no longer manage.

### Article 5 — Sharing and third-party platforms

When you choose to export or share files, or submit feedback through a service
such as GitHub, information is transferred to your selected location, recipient
or service. Review reports, configuration files and traces for sensitive
information before sharing. Recipients manage their own copies.

Android, module frameworks, Root managers, device manufacturers and third-party
services have their own data-handling practices, governed by their respective
policies.

### Article 6 — Your choices and security considerations

You can change or restore settings, disable the module scope, revoke Root
authorization in the Root manager, stop tests and decide whether to export or
share files. Declining optional diagnostics or tracing does not prevent
indicator display; revoking authorization may make the corresponding features
unavailable. You can also turn off automatic update checks in app settings,
check manually and revoke permission to install from this source in Android
settings.

You can view or delete local history in Guiyuan, manage shared-storage files
through your device's file manager, or clear app data and uninstall Guiyuan in
Android settings. Revoking authorization does not delete saved reports or
traces. Settings and history use app-private storage; shared files are subject
to Android storage access controls.

Where provided by applicable law, you may use the contact channel below to
request access to, copies of, correction or deletion of relevant personal
information, withdraw consent or exercise other applicable rights. Withdrawal
does not affect the lawfulness of prior processing based on consent.
Maintainers generally cannot directly access or delete information stored
solely on your device. For information submitted to third-party platforms,
contact the relevant recipient as appropriate.

### Article 7 — Updates and contact

For privacy inquiries, complaints or personal information rights requests,
contact the project through <https://github.com/CHS-Haple/Guiyuan/issues>.
Issues are public; do not submit personal information or private logs. If
private verification is necessary, first request a non-public contact method
without disclosing sensitive information. Report security vulnerabilities
through the private reporting channel in SECURITY.md. Material changes to this
policy will be notified in the app, and renewed consent will be requested when
required by applicable law.

---

## 简体中文

本隐私政策适用于归元（Guiyuan）应用及模块，说明本地运行、软件更新、诊断、性能测试、文件保存与分享涉及的信息及其处理方式。
归元是独立开源项目，由项目 GitHub 仓库所列维护者维护。

### 第一条 本地设置和运行数据

归元在本机处理电量、网络连接等 SystemUI 状态，用于显示状态图标。外观、语言、桌面图标及诊断偏好等设置保存在应用私有区域。
归元不设用户账户，并已关闭 Android 自动应用备份。

归元的联网权限仅用于应用内软件更新，包括获取 GitHub 最新正式版本信息及更新日志，以及用户主动下载官方安装包。支持手动检查与可选的自动检查。
自动检查默认关闭，启用后在应用进入前台时检查，通常距上次实际检查至少 24 小时，并遵循 GitHub 的限流重试限制，不在后台轮询。
下载由 Android 下载管理器执行，离开应用后仍可能继续；归元不会自动下载或安装更新。

GitHub 会接收 IP 地址等正常网络连接信息。归元不会通过自身联网功能上传设备标识、用户设置、运行数据、诊断报告或追踪文件。
用户主动导出、分享或提交反馈的情况见第五条。

### 第二条 权限与系统访问

SystemUI 作用域由模块框架授权，与 Android 应用权限和 Root 授权相互独立。您可以在模块管理器中调整或停用作用域。
首次使用引导和图标显示无需 Root。

归元使用 Root 读取诊断日志和系统资源数据、启停可选的 Perfetto 系统追踪，以及重启用户选定的作用域进程。
进入首次使用引导的权限页面时会检测 Root 状态；进入性能测试准备页时会检查资源数据读取能力及模块连接状态，相关检测可能触发 Root 授权提示。
进入运行诊断页面可能读取日志。性能测试、作用域进程重启、报告导出和分享、配置备份和恢复均由用户主动发起。

应用内安装更新需要 Android 的此来源安装权限，并由用户在系统安装界面确认。
归元校验安装包大小、SHA-256、软件包名、版本及签名，并通过 Android 安装流程提供经校验的私有副本供读取。该功能不使用 Root，也不静默安装。

### 第三条 诊断、性能测试与报告

运行诊断通过 Root 读取 LSPosed 模块相关日志，必要时读取并筛选 Android 系统日志。
读取系统日志可能接触其他应用的记录，归元仅将筛选后的记录用于诊断页面及报告。报告可能包含设备型号、软件版本、系统环境、运行状态及相关日志。

性能测试通过只读 Root 命令识别 SystemUI 进程，并测量 CPU、驻留内存及线程数。
用户发起测试后，归元记录可获得的设备型号、软件版本、测试时间、环境状态（包括充电、温度、省电模式、屏幕方向和亮度）、配置指纹，以及模块活动次数和耗时。
常规采样不会持续录制手势或屏幕内容。

自由复现测试期间使用前台服务，使采集在归元不可见时仍可继续，并在测试结束时停止。启用系统追踪后，归元会临时启动并停止 Perfetto 采集；
原始追踪可能包含系统及其他应用的线程调度、帧活动和相关运行信息。系统追踪会增加采集开销。

### 第四条 保存、备份与清理

设置保存在应用私有区域，通常保留至修改设置、清除应用数据或卸载应用。配置备份及恢复通过 Android 文件选择器，由用户选择文件或保存位置。
临时工作文件在使用结束后清理，异常遗留文件在相关功能再次运行时按管理规则处理。

清空运行日志仅在诊断页面及后续报告中排除清空前的记录，不删除框架或 Android 保存的原始日志。
分享报告时可能在 Download/Guiyuan 生成受管理的附件；下次成功分享同类报告时，归元尝试清理超过 24 小时的附件，并最多保留三份同类附件。
旧版普通报告文件及用户主动导出的文件不参与自动清理。

性能测试结果自动保存在应用私有历史中，最多保留 100 条，总容量上限为 4 MiB。达到上限时优先淘汰最旧的记录，单条记录超过容量上限时无法保存。
删除记录或清空历史时，归元尝试清理不再被其他记录引用的自动追踪文件。

自动生成的 Perfetto 追踪文件保存在 Download/Guiyuan，并关联保留的测试记录，不按时间过期。
读取历史、完成测试或删除记录时，
归元依据已保存的历史记录核对并管理追踪文件，最多保留 20 份，总容量上限为 1 GiB，超限时可能淘汰较早的测试记录及关联文件。
清理仅针对已核对归属、目录、生成名称及当前元数据的文件；无法确认归属的文件不予清理，清理失败可重试。通过文件选择器主动导出的文件及其他用户副本不参与自动清理。

软件更新的检查偏好、上次检查及重试时间、已提示版本标识、最近获取的公开更新日志，以及下载任务标识、公开安装包元数据和保存路径均保存在本机。
已完成下载的安装包存放在 Download/Guiyuan，供用户自行管理；确认取消下载时，系统下载管理器会尝试删除对应的未完成文件。
安装包私有校验副本保存在应用缓存中。清除应用数据或卸载应用后，归元可能无法继续管理共享存储中的安装包、报告或追踪文件。

### 第五条 分享与第三方平台

当您主动导出或分享文件，或通过 GitHub 等平台提交反馈时，相关信息会传输至您选择的位置、接收方或服务。
分享前请检查报告、配置文件及追踪文件是否包含敏感信息。接收方自行管理其保存的副本。

Android、模块框架、Root 管理器、设备厂商及第三方服务有各自的数据处理规则，其独立处理行为适用各自的隐私说明。

### 第六条 您的选择与安全提示

您可以修改或恢复设置、停用模块作用域、在 Root 管理器中撤销 Root 授权、停止测试，并自主决定是否导出或分享文件。
不使用可选诊断或追踪功能不影响图标显示，撤销相关授权可能使对应功能不可用。
您也可以在应用设置中关闭自动检查更新、手动检查版本，并在 Android 设置中撤销此来源的安装权限。

您可以在归元中查看或删除本地历史记录，在设备文件管理器中管理共享存储文件，或通过 Android 设置清除应用数据和卸载应用。
撤销授权不会删除已保存的报告或追踪文件。设置及历史记录使用应用私有存储，共享文件受 Android 存储访问机制管理。

在适用法律规定的范围内，您可以通过下述联系渠道申请查阅、复制、更正或删除相关个人信息、撤回同意及行使其他法定权利。
撤回同意不影响撤回前基于同意开展的个人信息处理活动的效力。维护者通常无法直接访问或删除仅保存在您设备上的信息；
对于已提交至第三方平台的信息，您可联系相应接收方。

### 第七条 政策更新与联系

隐私咨询、投诉或个人信息权利请求可通过项目 Issues（
<https://github.com/CHS-Haple/Guiyuan/issues>）联系维护者。
Issues 为公开渠道，请勿提交个人信息或私人日志；如需非公开核验，请先提出不含敏感信息的联系请求。
安全漏洞请按 SECURITY.md 的说明通过私密渠道报告。本政策发生重要变更时，归元将在应用内提示，并在依法需要时重新取得同意。
