# Privacy Policy / 隐私政策

[Terms of Use / 使用条款](TERMS.md)

Last updated / 最后更新: **2026-12-06**

## English

This Privacy Policy applies to the Guiyuan app and module. It explains
information handled during local operation, diagnostics, performance testing,
file export, and sharing. It applies only to Guiyuan; Android, module
frameworks, Root managers, and third-party apps may have their own
data-handling practices.

### Article 1 — Local preferences and runtime data

Guiyuan processes SystemUI information, including battery and connectivity
states, locally to render its interface. It does not automatically upload this
runtime information to maintainers. Appearance, language, launcher icon, and
diagnostic preferences are also stored locally.

The Guiyuan app does not provide user accounts, does not declare the Android
INTERNET permission, and has disabled Android automatic app backup.

### Article 2 — Permissions and system access

Guiyuan uses the SystemUI scope granted by a compatible module framework to
read local battery and connectivity states and adjust their display. Module
scope, Android app permissions, and Root authorization are distinct. Scope
authorization and its effective state depend on the framework service; you can
enable, change, or disable the scope in the corresponding module manager. Root
is optional and is used for diagnostic log access, performance testing and
related process maintenance. Initial setup and indicator display do not
require Root.

Opening the first-run Permissions page checks Root status and may trigger an
authorization prompt from the Root manager. Opening performance test
preparation checks whether SystemUI resource data can be read through Root;
starting a test, reading diagnostic logs, exporting or sharing reports, and
maintaining processes require your action or confirmation. Reading this policy
or completing setup does not automatically start those operations.

### Article 3 — Diagnostics, performance testing and reports

Diagnostics can currently use Root to read relevant entries from LSPosed module
log paths. If that source is unavailable, Guiyuan may read system logs and
filter entries related to the module. Reading system logs may encounter entries
from other apps; the diagnostics view and reports use only filtered records.

Reports you choose to generate may contain version, device model, system
environment, runtime state, relevant logs or performance measurements. Guiyuan
does not submit reports automatically. Review them for device identifiers or
other sensitive details before exporting or sharing.

Performance tests use read-only Root commands to identify SystemUI and read
process and system CPU counters, memory and thread counts. User-initiated
tests also collect device and app versions, timing, environment observations,
configuration fingerprints and aggregate module activity. Routine sampling
does not continuously record gestures or screen contents. Process-wide
CPU data does not measure Guiyuan-exclusive resource use or energy.
Free reproduction uses a foreground service during the user-initiated test
so collection can continue while Guiyuan is not visible. The service ends
with the test.

When system tracing is enabled for a test, Guiyuan starts a temporary
Perfetto system capture.
Raw traces may include thread scheduling, frame and activity information from
the system and other apps. Guiyuan processes this locally and never uploads
traces automatically.

### Article 4 — Storage, backup, and deletion

Appearance, feature, and diagnostic preferences are stored in the app-private
area and generally remain until you change them, clear app data, or uninstall
Guiyuan. Configuration backup and restore require your action through the
Android document picker and a file or location you select. Clearing app data or
uninstalling normally removes app-private data, but not copies you saved or
shared elsewhere.

Clearing logs excludes pre-clear records from diagnostics and later reports.
It does not delete original framework or Android logs. Report sharing may
create managed attachments in Download/Guiyuan. Following a successful new
share, Guiyuan attempts to remove its same-kind managed attachments older than
24 hours and retain at most three per kind. Cleanup is best-effort and runs only
after another successful share. Legacy ordinary report names, documents saved
through the file picker and third-party copies are not automatically pruned.

Performance history is app-private and holds at most 100 records within 4 MiB.
When a new record exceeds the capacity, the oldest records are retired until
it fits. A new record larger than the limit on its own cannot be saved. Users
can delete records or clear history. Automatic Perfetto traces are saved to
Download/Guiyuan. After acknowledgment of this policy, Guiyuan attempts
cleanup at app startup and after successful publication, retaining up to
7 days, 20 files and 1 GiB in total, removing oldest owned automatic files
first. History deletion does not directly delete traces. Explicit document
picker copies and files not identified as Guiyuan-owned automatic captures
are excluded. Clearing app data or uninstalling ordinarily removes app-private
history but not exported reports, shared traces or third-party copies.

### Article 5 — Sharing and third-party platforms

Guiyuan does not automatically send preferences, system state, diagnostic
reports or performance reports to maintainers. Information reaches a
destination or service you choose only when you export a file, use system
sharing, or submit feedback through a platform such as GitHub. Saved copies
and third-party submissions are managed by their respective recipients.

Independent data processing by Android, module frameworks, device manufacturers,
and other apps is outside Guiyuan's control. This policy does not replace their
privacy notices.

### Article 6 — Your choices and security considerations

You can change or restore Guiyuan settings, modify or disable the SystemUI
scope in the relevant module manager, and decide whether to grant optional
Root access, run performance tests, generate reports, or share files. Revoking
a permission may make related features unavailable. You can also clear Guiyuan
app data or uninstall the app through Android system settings.

Before exporting or sharing reports or configuration files, review them for
personal information, device identifiers, or other sensitive content. Guiyuan
cannot control data already received or retained by other software, or
guarantee the absolute security of third-party storage.

Where provided by applicable law, you may request access to, copies of,
correction of, or deletion of relevant personal information, or exercise other
applicable rights. Guiyuan has no user accounts or centralized server-side store
of user profiles; maintainers generally cannot directly access or delete
information stored only on your device. For information submitted to third-party
platforms, you may need to contact the relevant recipient.

### Article 7 — Updates and contact

Guiyuan is an open-source project maintained by the maintainers listed in its
GitHub repository. For privacy inquiries, data-handling questions, or relevant
rights requests, first use the repository
[Issues](https://github.com/CHS-Haple/Guiyuan/issues). Issues are public: do not
submit personal information, private logs, or other sensitive material. For
requests requiring private verification, first open an Issue without personal
information so maintainers can establish whether a suitable non-public contact
method is available. Do not send sensitive material until a secure route has
been confirmed. Report security vulnerabilities privately as described in
SECURITY.md; that channel is not a general private inbox for privacy inquiries.
Changes to processing purposes, methods, categories of information, or other
material disclosures will be reflected in this policy and notified in the app;
where the law requires fresh consent, a separate confirmation will be requested.

---

## 简体中文

本隐私政策适用于归元（Guiyuan）应用及模块，说明其在设备本地运行、诊断、性能测试、文件导出与分享过程中涉及的信息及处理方式。本政策仅适用于归元本身；
Android、模块框架、Root 管理器及第三方应用的独立数据处理行为，应以各自的说明为准。

### 第一条 本地设置和运行数据

归元在设备本地处理 SystemUI 的电量、网络等状态以呈现界面，不会自动向项目维护者上传这些运行信息。外观、语言、桌面图标与诊断偏好等设置也保存在本机。

归元应用不提供用户账户，未声明 Android 的 INTERNET（网络访问）权限，并已关闭 Android 应用自动备份。

### 第二条 权限与系统访问

归元通过兼容模块框架授予的 SystemUI 作用域读取本机电量、网络连接等状态并调整其显示。模块作用域、Android 应用权限及 Root 授权彼此不同。
作用域授权及实际生效情况由当前框架服务决定，您可在对应的模块管理器中启用、调整或停用。Root 为可选权限，用于诊断日志读取、性能测试及相关进程维护；
首次引导和图标显示无需 Root。

进入首次引导的权限页面时，归元会检测 Root 状态，并可能触发 Root 管理器的授权提示。进入性能测试准备页时，
归元会通过 Root 检查 SystemUI 资源数据能否读取；开始测试、读取诊断日志、导出或分享报告及执行进程维护均需您主动发起或确认。
阅读本政策或完成首次引导不会自动开始上述操作。

### 第三条 诊断、性能测试与报告

诊断功能当前可通过 Root 读取 LSPosed
模块日志路径的相关记录；无法使用该来源时，可能读取系统日志并筛选归元的记录。读取系统日志时底层可能接触其他应用的日志；诊断页面及报告仅使用筛选后的记录。

您主动生成的报告可能包含版本、设备型号、系统环境、运行状态、相关日志或性能测量结果。归元不会自动提交报告；导出或分享前，请检查是否含有设备标识或其他敏感信息。

性能测试通过只读 Root 命令识别 SystemUI 进程，读取 CPU、内存和线程数据。用户主动开始测试后，
归元还会记录设备及应用版本、测试时间、环境状态、配置指纹和模块活动汇总数据。
常规采样不会持续录制手势或屏幕内容。进程整体 CPU 数据不能衡量归元独占资源占用或能耗。
自由复现在用户主动测试期间使用前台服务，使归元不可见时仍可继续采集。服务在测试结束时停止。

为测试启用系统追踪时，归元会临时启动 Perfetto 系统追踪。原始数据可能包含系统及其他应用的线程调度、帧活动和相关运行信息。
追踪在本机处理，不会自动上传。

### 第四条 保存、备份与清理

外观、功能及诊断偏好等设置保存在应用私有区域，通常保留至您修改设置、清除应用数据或卸载应用。配置备份及恢复需由您通过 Android
文件选择器主动发起，并选择文件或存储位置。清除应用数据或卸载应用通常会移除应用私有数据，但不会删除您自行保存或已分享的副本。

清空日志只会在诊断页面和后续报告中排除清空前的记录，不会删除框架或 Android 保存的原始日志。
主动分享可能在 Download/Guiyuan 生成归元管理的报告附件。
下次成功生成同类分享附件后，归元会尝试删除其中超过 24 小时的文件，并将每类保留数量限制在三份以内。
清理只在后续成功分享时触发，也可能因系统限制失败。旧版普通报告文件、文件选择器主动导出的文件及第三方副本不参与自动清理。

性能测试历史保存在应用私有目录，最多 100 条，总容量上限为 4 MiB。新记录导致超限时，归元会优先淘汰最旧记录。
单条新记录超过容量上限时无法保存。用户可以删除记录或清空历史。自动生成的 Perfetto 追踪文件保存至
Download/Guiyuan。确认本政策后，归元会在应用启动及新追踪保存成功后尝试清理自身生成的自动追踪文件，
最多保留 7 天、20 份，总容量不超过 1 GiB，优先清理较早文件。删除测试记录不会直接删除追踪文件。
通过文件选择器主动另存的副本，以及无法确认归元拥有且自动生成的文件，不参与自动清理。
清除应用数据或卸载应用通常会删除私有记录，不会删除已导出的报告、共享目录中的追踪文件或第三方副本。

### 第五条 分享与第三方平台

归元不会自动向项目维护者发送设置、系统状态、诊断报告或性能测试报告。只有当您主动导出文件、使用系统分享功能，或者向 GitHub 等平台提交反馈时，相关信息才会进入您选择的位置或服务。保存后的文件和第三方平台上的内容由相应接收方管理。

Android、模块框架、设备厂商及其他应用的独立数据处理行为不属于归元控制范围；本政策不替代它们各自的隐私说明。

### 第六条 您的选择与安全提示

您可以在归元中修改或恢复设置，在对应的模块管理器中调整或停用 SystemUI 作用域，并自行决定是否授予可选 Root 权限、运行性能测试、
生成报告或分享文件。撤销相关权限可能导致对应功能不可用。您也可以通过 Android 系统设置清除归元的应用数据或卸载应用。

导出或分享报告、配置文件前，请检查其中是否包含个人信息、设备标识或其他敏感内容。归元无法控制其他软件已接收或保存的数据，也不保证第三方存储环境的绝对安全。

在适用法律规定的范围内，您可以就相关个人信息提出查阅、复制、更正、删除或其他权利请求。归元不设用户账户，也没有集中保存用户资料的服务端系统；维护者通常无法直接访问或删除仅保存在您设备上的信息。对于已提交至第三方平台的信息，您可能需要向相应接收方提出请求。

### 第七条 政策更新与联系

归元是由项目 GitHub 仓库所列维护者维护的开源项目。隐私咨询、数据处理疑问及相关权利请求可先通过该仓库的
[Issues](https://github.com/CHS-Haple/Guiyuan/issues) 提出；Issues
为公开渠道，请勿提交个人信息、私人日志或其他敏感材料。如需非公开核验，请先在公开 Issues
中提出不包含个人信息的联系请求，由维护者确认是否有合适的非公开沟通方式。在确认安全渠道前，请勿发送敏感资料。安全漏洞请按 SECURITY.md 的说明使用
GitHub
私密漏洞报告渠道，该渠道不作为一般隐私咨询的私信入口。若处理目的、方式、信息种类或其他重要告知事项发生变化，项目将更新本政策并在应用内提示；依法需要重新取得同意的，将另行请求相应确认。

---
