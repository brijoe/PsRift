# 第一批串流设置 / Stream settings

本批只接通设置与原有 JNI 接口，**原始 Momiji1.1.4 ARM64 so 不变**。新增选项不代表卡顿已解决，不会自动改变现有用户配置或发起串流。

## 预设和自定义

旧预设保持原值，避免升级后悄悄改变画质：流畅720p60/10Mbps，均衡1080p60/15Mbps，清晰1080p60/25Mbps。它们不声称等同 Momiji 的同名预设（Momiji流畅为5Mbps）。

手动调整分辨率、帧率或码率后自动进入“自定义”。进入自定义先保留当前请求参数；切回预设后可再次调整。

- 分辨率：640×360、960×540、1280×720、1920×1080。
- 帧率：30或60fps，真正传入ConnectVideoProfile，而不是只改变显示标签。
- 码率：5/10/15/20/25Mbps快选，±1Mbps手柄步进，范围2–100Mbps。
- 推荐：按Chiaki原生分辨率预设使用2/6/10/15Mbps，不是持续测速或智能动态码率。30fps不会自动宣称码率减半。
- 编码：H264默认兼容、H265可选；能力检查不等于实际低延迟验证，不支持时明确提示，不启用HDR。

分辨率/帧率/目标码率/编码在**下次连接**生效。会话创建时解析并冻结整份请求；中途改偏好不会让Surface帧率提示、后端参数和报告各用不同配置。报告读取同一解析模型。

## 显示与统计

- 适应FIT：保持完整16:9画面，必要时留黑边。
- 填满FILL：保持比例但裁掉边缘，Surface被容器裁切。
- 拉伸STRETCH：填满屏幕，可能变形。

这里只调整显示范围，不改请求分辨率、不重新连接，可在串流菜单即时切换并保存。所有当前分辨率均16:9；画面比例不是旋转、放大游戏内部视野或改变游戏分辨率。

实时统计可隐藏，或选择：
- 简洁：实际Mbps、解码释放帧率、区间丢包、连接时RTT。
- 详细：再显示解码平均/峰值、帧间隔峰值、音频缓冲低水位。原始so没有实验诊断接口，不显示虚构的音频欠载零值，也不追加无用的实验诊断提示。

统计模式可在会话菜单即时切换。30fps统计启发式按30fps目标判断，不误用60fps阈值；任何“平稳”标签均不是可玩性认证。RTT不是按键到画面延迟。

## Validation

- StreamSettingsTest:42request/migration checks; VideoFitModeTest:20display bounds checks.
- RP6 Compose checks:130bilingual checks covering custom540p30/5Mbps, recommendation6Mbps, display/stats preferences and safe restoration of the original preference set. No stream, wake or pairing operation is performed by these UI checks.
- StreamTelemetryTest includes30fps-target grading and actual30fps counter-rate checks (16checks total).
- RP6 stream-overlay checks:70bilingual checks passed, including display/stats submenu return paths. An additional frozen-settings identity assertion was added afterward but its device run was skipped because the user had resumed RealStreamActivity; it is not counted as passed.
- JNI binary is verified against the exact official reference SHA256 `19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084`.

These are settings/configuration/display checks, not proof that every codec/resolution is accepted by a real PS5 or that audio/video stutter is fixed. GitHub Release remains paused.
