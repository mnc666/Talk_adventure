# 拾语味 · 0.3.2-beta

在 Android Studio 打开仓库根目录，运行 `englishwei`。应用 ID 为 `com.englishwei.app`。旧应用仍在 `app` 模块。这个版本面向受邀测试者，移动端与内测服务必须配套。

## 在 Android Studio 运行

1. 使用 JDK 17 或 Android Studio 的 JBR、Android SDK 35、Platform Tools。顶部选择 `englishwei`，等待 Gradle 同步完成。
2. 未配置服务地址的 Debug 包可拍照、圈选、保留草稿、回看本机历史。在线激活、识图、评分和字幕需要[内测服务](../deploy/README.md)。发布构建缺少地址会停止。
3. 在开发者自己的 Gradle 用户目录的 `gradle.properties` 中设置 `englishwei.url=https://api.example.com/`。把示例替换成已部署并验证证书的地址，保留末尾的斜杠。重新同步并构建。也可单次传入 `-Penglishwei.url=https://api.example.com/`。不要加入供应商密钥。
4. 打开 `MainActivity.kt` 查看导航，`ui/HomeScreen.kt` 的预览可以检查难度切换。运行后默认进入“本机模式”。点击首页的“本机模式”或右上角齿轮，在“了解并开启在线服务”中阅读说明。同意开启后输入管理员发放的个人邀请码。首页的“内测用量”可查看识图、评测、字幕的用量、预占量和恢复时间。
5. 拿到实际 App 备案号后，在用户级 Gradle 配置中设置 `englishwei.icp`，填写带末尾 A 的完整 App 备案号。保持空值时不展示编号。构建时校验格式，具体号码和归属须人工核对。首页和“设置与隐私”提供工信部查询入口。内测说明按现有实现编写，公开发布前请核实运营主体、反馈渠道、数据保留期限及供应商条款。

## 本机模式与在线服务

- 首次安装和首次升级到本版均默认暂停在线服务。开关随安装保存，更新服务地址或授权版本时会重新征求同意。关闭服务不解绑，也不会删除学习记录。
- 本机跟读可以完成训练，可回放录音，不评测也不会在重新启用后补传。需要评分时开启服务后重新跟读，重录会替换同一目标的旧待评。手动修改英文字幕时可直接填写中文。
- 已开启服务时临时断网，之前授权的待办按原规则恢复。手动关闭服务会取消网络调用并暂停调度。重新开启后只恢复当前绑定的待办，保留原限额时间。可能已发出的请求会先查原任务。逐条撤回字幕在本机立即生效，撤回指令待恢复后发送。
- 首页的“英文手写练习”可在激活前试写 5 个示例词，选定候选后在本机评分。试写不写入正式记录。首次缺少模型时显示下载按钮。模型下载独立于内测网关，Google ML Kit 也可能联网处理更新与使用指标，详见 [ML Kit 条款](https://developers.google.com/ml-kit/terms)。

## 拍照与练习

1. 选择难度，沿物体边缘按住拖动，松手闭合。预览白底圈选图。确认后清除原图，只向内测服务发送圈选图、难度和本次请求号。避开隐私内容。
2. 未启用或未激活时点“保存到本机”保留圈选图。断网或当天识图额度耗尽后，从首页打开原草稿，点“重新识图”。手机不会在后台发送照片。
3. 选择要学的单词或短语，按原文顺序训练。可先跟读，再手写和确认候选。不选词可直接练双语原文。整段录音保存后可进入完成页，单句练习不提前完成。
4. 开启在线服务后跟读和已授权字幕独立补发。首次缺少手写模型时点“下载英文手写模型”，示范朗读依赖系统英语语音。视频保存在手机内，生成字幕要逐条授权，只提交必要音轨与翻译文本。撤回会停止待办，已经转交的内容无法收回。见[语音和字幕验收](docs/M2-XFYUN.md)。
5. 换机或清除应用数据后联系管理员重置。旧安装会话失效，用量保留，本地素材不会自动迁移。第一次激活使用原安装的本地学习记录，旧待评录音不会自动转给新绑定。切换其他测试身份时，数据库和媒体目录分开。

### 圈选画笔

下图由真机上的 `CropOverlayView` 使用公开样图和模拟触摸轨迹绘制。起点有白色圆环，绿色线条只显示已经画过的路径。松手后才闭合并压暗圈外，实际导出时圈外变为白色。示例图只用于项目说明，不打包进应用。

![画笔跟随手指的绘制状态](docs/brush-preview.png)

### 调整提示词

提示词保留在 `englishwei/src/main/res/raw`。内部 Python 服务通过 `backend/prompts.py` 读取文件。修改后重新测试并构建适配器镜像。已保存的原文不会改变。

| 文件 | 作用 |
| --- | --- |
| vision_task.txt | 限制可见事实，忽略白底遮罩及图内指令。看不清时返回 unclear |
| vision_basic.txt、vision_intermediate.txt、vision_advanced.txt | 基础档突出一个主体，中等档说明位置或动作，进阶档使用自然修饰和从句 |
| vision_format.txt | 约定中英文、逐词语境义、原形、词性、义项标识和可整组学习的短语 |
| vision_partial_view.txt | 检查局部图，例如只看得见内壁颜色时不能推断整个容器的颜色 |

手机端按原文顺序计算每个单词的出现序号，检查词义与位置是否对齐。重复词不会被合并。缺词或标注错位会触发重试提示，无效的可选短语会被丢弃。

### 旧版网关的豆包实测样例

使用 [scikit-image 的公开咖啡照片](https://scikit-image.org/docs/0.24.x/api/skimage.data.html#skimage.data.coffee) 和局部白底裁剪图，通过 JVM 上的项目 Retrofit 接口、本机网关和方舟调用，返回后运行 Kotlin 校验。以下是调试过程中不同轮次的实际输出，词数按出现次数统计。末次补充局部图规则后单独复测了裁剪图。输出会随图片和模型变化。

| 输入 | 英文原文 | 单词数 | 可选短语 |
| --- | --- | ---: | --- |
| 基础 | A red cup sits on a saucer. | 7 | sits on |
| 中等 | A red cup sits on a matching saucer. A metal spoon lies beside the cup on the saucer. | 18 | sits on、beside the cup、on the saucer |
| 进阶 | A red cup with a white interior holds a small amount of brown liquid, while a silver spoon rests beside it on the matching saucer. | 25 | a small amount of、rests beside、on the matching saucer |
| 进阶，只见杯内 | A small amount of amber liquid rests at the bottom of the container, with a curved highlight along its surface. | 20 | A small amount of、at the bottom of、along its surface |

局部图早期输出曾把白色内壁当成整个容器的颜色，末次结果没有推断外壁颜色，也没有提到碟子或勺子。纯白图返回 HTTP 422 和 `unclear`。联调中遇到过 502 和超时，以上为通过校验的样例。自动校验能检查结构、词序、连续短语等，语义和画面是否一致仍需对照原图核实。

## 代码入口

| 位置 | 行为 |
| --- | --- |
| MainActivity、ui | 单 Activity、Compose Navigation、共享 ExploreViewModel。相机仅在进入拍照页后申请权限 |
| ui/CameraScreen、image | CameraX 通过 Camera2 工作。点按对焦，按显示方向拍摄，读取 EXIF 后采样。单指画轮廓，双指缩放移动，逆矩阵映射到校正后的图像 |
| data/Store、schemas | Room v1 → v2 → v3 自动迁移。圈选图先落私有目录，选词、词义和记忆进度保留。新表保存训练步骤、作答历史、待办任务、视频与字幕 |
| ui/BetaDialog、data/BetaApi、data/SessionVault | 激活、用量、刷新、撤销与 Android Keystore 保护的会话 |
| data/LocalProfiles | 按内测身份隔离本机资料，按设备绑定校验待办 |
| data/VisionApi、domain/DescriptionParser | 通过内测 API 发送已确认的 JPEG，验证双语描述、单词及短语 |
| domain/Scene | 依据原文位置和出现次序标记词语。首版要求模型同时返回逐词释义，识图后可断网选词 |
| ui/TrainingScreen、ui/InkPad、data/Training | 单卡跟读、逐词手写、候选确认、纠错与退出续练。完成新词后安排次日复习 |
| ui/PassagePracticeScreen、media/SpeechAudio | 逐句练习、整段手动结束、历史与补录 |
| ui/VideoCaptureScreen、ui/FilmScreen、data/Videos | CameraX 提词预览，Media3 回放和字幕修订 |
| data/PracticeSync、backend/xfyun.py | WorkManager 联网补评与字幕处理，分别调用专业评测、录音转写与翻译接口。缺少凭据时不生成分数 |

### 服务边界

`englishwei.url` 是手机端唯一的在线服务入口。手机使用内测会话。ASP.NET Core 验证资格、绑定、每日限额与任务归属，再请求内部适配器。豆包模型配置为 `doubao-seed-evolving`。供应商密钥只由适配器读取。没有电脑服务或个人密钥回退。`Run-EnglishWei.cmd` 和 `backend/server.py` 的调试入口仅为旧版保留。

[OpenAPI 契约](../gateway/openapi.json)列出请求和响应。[本地验证说明](../checks/README.md)介绍如何检查服务、数据库与模拟结果。设备端只访问自己的任务，字幕订单号保留在后台。

## 验证与当前边界

```powershell
.\gradlew.bat :englishwei:assembleDebug :englishwei:testDebugUnitTest :englishwei:assembleDebugAndroidTest
python -m pip install -r checks/requirements.txt
python -B -m unittest discover -s backend -v
python -B checks/test_room_sql.py -v
# 以下测试使用专用测试手机或模拟器。会中断当前应用，请先保存正在进行的工作。
adb install -r -t englishwei/build/outputs/apk/debug/englishwei-debug.apk
adb install -r -t englishwei/build/outputs/apk/androidTest/debug/englishwei-debug-androidTest.apk
adb shell am instrument -w com.englishwei.app.test/androidx.test.runner.AndroidJUnitRunner
# 主动下载并验证英文手写模型，已下载后可将 download 改为 offline 检查本地复用
adb shell am instrument -w -e ink download -e class com.englishwei.app.InkModelTest com.englishwei.app.test/androidx.test.runner.AndroidJUnitRunner
```

Room 测试覆盖 v1 和 v2 升级到 v3。电脑 SQLite 测试回放编译器生成的 SQL。设备测试另检查 Android 运行时、续练、拼写历史、迟到评分、字幕修订和 Keystore。`SessionDeviceTest` 使用独立测试数据。模拟服务不校验真实模型质量。签名不匹配时不要卸载有学习记录的原应用。

如果 `compressDebugAssets` 报 `already contains entry`，先停止并行构建。不要排除 ML Kit 的 `assets/manifest.json` 或 `assets/packmapping.pb`。可执行 `.\gradlew.bat :englishwei:clean :englishwei:assembleDebug` 重新生成模块产物。自定义 Gradle 项目缓存的独立构建应同时隔离构建输出，避免和 Android Studio 共用中间文件。

| 真机验收项 | 操作与预期 |
| --- | --- |
| 权限 | 冷启动无权限弹窗。拒绝拍摄后仍能回首页查看历史 |
| 方向与遮罩 | 在物体边缘放置明显干扰物。横竖拍、缩放、平移后核对笔尖是否跟手，落笔后线条保持开放，松手后闭合。预览图的圈外应为白色，圈内无笔迹 |
| 真实模型 | 分别测试三档难度，确认描述只涉及可见事实。记录耗时和失败类型 |
| 弱网与恢复 | 拔掉 USB 后用手机联网识图。断网时保存草稿，重开后手动重试，同一条探索不会重复保存 |
| 保存 | 同选单词及包含它的短语，再取消、重选、保存。强停重开后检查顺序、语境义和照片。另测空选保存 |
| 旧版兼容 | 同机启动旧版并确认原数据不变。连续进出相机 30 次，观察相机释放和内存 |

选词保存后进入训练卡，无生词时进入双语原文。整段录音保存后允许进入完成页，待评分和需补录分别显示。视频可选，授权后才生成字幕。正式复习页面、创作、AR、外教与云同步留待后续里程碑。
