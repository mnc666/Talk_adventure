# 英语味 · Android 真机开发版

M1 的拍照、圈选和选词已接入 M2 的训练、整段跟读和视频。应用 ID 为 `com.englishwei.app`，独立使用 `englishwei.db` 和 `com.englishwei.app.files`。保留原 `app` 模块。Android Studio 打开仓库根目录，运行配置选择 `englishwei`。

**验证第一张训练卡**　查看 [讯飞官方资料、配置方法和验收表](docs/M2-XFYUN.md)。有历史探索时可直接续练。示范朗读依赖系统离线英语语音，首次手写需要联网下载英语模型。使用讯飞评测时在电脑终端运行 `.\Run-EnglishWei.cmd --attach --xfyun`。讯飞凭据在电脑输入，豆包识图单独在手机设置。

## 用 Android Studio 开发

1. 通过 File → Open 打开 `F:\Talk_adventure`，等待 Gradle 同步完成。顶部运行配置选择 `englishwei`，旧版配置为 `app`。
2. 在 Project 视图中展开 `englishwei/src/main/java/com/englishwei/app`。从 `MainActivity.kt` 查看导航，从 `ui/HomeScreen.kt` 修改首页。界面由 Jetpack Compose 编写。
3. 打开 `HomeScreen.kt` 后点击编辑器右上角的 Split 或 Design。首次预览如提示 Build & Refresh，请先构建模块。交互式预览可切换三档难度，不会打开相机、读写学习记录或请求识图。
4. 选中新版源文件后，使用 Build → Make Module 构建新版。连接已授权的 Android 手机或选择可用的模拟器，点击 Run 或 Debug 可直接部署调试。首页、拍照和本机草稿无需模型密钥。
5. 在 `englishwei/src/test` 下运行本地单元测试。相机和数据库的设备验证需要已连接的设备。识图联调在手机的「豆包识图」中完成。

## 在手机上直连豆包识图

安装 `englishwei` 后，使用手机的 Wi-Fi 或移动网络即可识图，不用启动 Python、插 USB 或配置端口转发。模型固定为 `doubao-seed-evolving`。旧版手机上尚未完成的识图草稿也可直接重试。

1. 在[火山方舟 API Key 管理](https://ark.volcengine.com/region:cn-beijing/apiKey)找到有此模型调用权限的项目。已有可用的方舟 API Key 即可。模型权限和额度以该项目为准。详见[获取 API Key](https://console.volcengine.com/ark/region%3Acn-beijing/docs/api-key)。
2. 打开「英语味」，点首页右上角「配置豆包识图」，将密钥本身填入「方舟 API Key」，点「保存到本机」。不加 Bearer，不填写网址、模型 ID 或其他服务的密钥。保存不会调用模型。
3. 可选「测试识图」。手机现场生成白底红色圆形，发送一次请求，展示模型返回的中英描述。测试不会访问相机、相册或写入学习历史，可能计费。点「完成」回到原页面。
4. 选难度，点「开始拍照」，沿物体边缘按住拖动，松手闭合。点「预览圈选图」检查白底范围。只有点「确认并识图」才发送这张图和难度提示。请避开敏感内容。原图在确认后清除。
5. 若未配置密钥，点「保存并配置豆包」可先留存圈选图。设置后点「重新识图」。断网时可从首页的「继续上次」或「最近照片」打开同一条草稿。重复提交可能再次计费。
6. 回到首页点「豆包识图」可更换或清除密钥。密钥通过 Android Keystore 管理的 AES-GCM 密钥加密，密文存放在应用私有的免备份目录，升级应用可保留。清除本地密钥不影响历史或方舟控制台的密钥。不要把密钥放进聊天、截图、仓库或 APK。

手机直连面向自用。建议每个用户自行配置自己的密钥，为项目设置合适的权限和用量限制。发布时切勿在客户端共享开发者密钥。跟读评测、语音转写和字幕翻译另走[讯飞调试服务](docs/M2-XFYUN.md)，识图不依赖这些服务。

### 圈选画笔

下图由真机上的 `CropOverlayView` 使用公开样图和模拟触摸轨迹绘制。起点有白色圆环，绿色线条只显示已经画过的路径。松手后才闭合并压暗圈外，实际导出时圈外变为白色。示例图只用于项目说明，不打包进应用。

![画笔跟随手指的绘制状态](docs/brush-preview.png)

### 更换开发电脑

使用 JDK 17 或工程现有的 Android Studio JBR、Android SDK 35、Platform Tools。在仓库根目录执行 `.\gradlew.bat :englishwei:assembleDebug`。只做拍照识图，无需安装 Python。可选的语音后端依赖单独记录在 `backend/requirements.txt`。

### 调整提示词

在 Android Studio 的 Project 视图打开 `englishwei/src/main/res/raw`。修改后重新运行模块，已保存的历史原文保持原样。Python 兼容接口通过 `backend/prompts.py` 读取同一套文本，仅用于保留早期调试能力。手机识图不会调用该接口。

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
| data/Store、schemas | Room v1 → v2 自动迁移。圈选图先落私有目录，选词、词义和记忆进度保留。新表保存训练步骤、作答历史、待办任务、视频与字幕 |
| ui/ArkSettingsDialog、data/ArkKeyStore | 加密保存、更换和清除手机密钥，支持使用自动生成的圆形图验证模型 |
| data/VisionApi、domain/ArkResponse | 手机通过 HTTPS 直连火山方舟，解析、验证模型输出 |
| domain/Scene | 依据原文位置和出现次序标记词语。首版要求模型同时返回逐词释义，识图后可断网选词 |
| ui/TrainingScreen、ui/InkPad、data/Training | 单卡跟读、逐词手写、候选确认、纠错与退出续练。完成新词后安排次日复习 |
| ui/PassagePracticeScreen、media/SpeechAudio | 逐句练习、整段手动结束、历史与补录 |
| ui/VideoCaptureScreen、ui/FilmScreen、data/Videos | CameraX 提词预览，Media3 回放和字幕修订 |
| data/PracticeSync、backend/xfyun.py | WorkManager 联网补评与字幕处理，分别调用专业评测、录音转写与翻译接口。缺少凭据时不生成分数 |

### 手机识图的请求与返回

`data/VisionApi.kt` 通过 Retrofit 和 OkHttp 直接请求 `https://ark.cn-beijing.volces.com/api/v3/responses`。仅向该地址使用本机的方舟凭据，关闭重定向和连接失败自动重试。传入的 `input_image` 为已确认的白底 JPEG，`input_text` 为难度和双语教学要求，设置 `store=false`。实际数据处理按服务商政策执行。原始相片、用户词库及练习录音不会随识图请求发送。

`domain/ArkResponse.kt` 只解析助手消息中的 `output_text`。通过校验后，才把英汉原文、单词语境义和短语一并保存到 Room。密钥错误、额度不足、断网、超时、看不清图片和标注不完整分别提示。已提交的请求可能计费，停止等待无法撤回已发出的请求。

`englishwei.url` 只供可选的讯飞语音与翻译网关使用。旧接口 `POST /v1/explorations/describe` 仍可单独运行测试，手机识图不再通过此接口。

## 验证与当前边界

```powershell
.\gradlew.bat :englishwei:assembleDebug :englishwei:testDebugUnitTest :englishwei:assembleDebugAndroidTest
python -m unittest discover -s backend -v
# 以下测试使用专用测试手机或模拟器。会中断当前应用，请先保存正在进行的工作。
adb install -r -t englishwei/build/outputs/apk/debug/englishwei-debug.apk
adb install -r -t englishwei/build/outputs/apk/androidTest/debug/englishwei-debug-androidTest.apk
adb shell am instrument -w com.englishwei.app.test/androidx.test.runner.AndroidJUnitRunner
# 主动下载并验证英文手写模型，已下载后可将 download 改为 offline 检查本地复用
adb shell am instrument -w -e ink download -e class com.englishwei.app.InkModelTest com.englishwei.app.test/androidx.test.runner.AndroidJUnitRunner
```

常规测试使用样本，不消耗模型额度。真机升级前后对比原有六张业务表，数据一致。另在隔离测试库覆盖旧版四种探索状态、退出续练、拼写历史、迟到评分、字幕授权与修订。英文手写模型首次下载与免下载复用均返回候选。语音服务真实评分和视频字幕质量需单独验收。

如果 `compressDebugAssets` 报 `already contains entry`，先停止并行构建。不要排除 ML Kit 的 `assets/manifest.json` 或 `assets/packmapping.pb`。可执行 `.\gradlew.bat :englishwei:clean :englishwei:assembleDebug` 重新生成模块产物。自定义 Gradle 项目缓存的独立构建应同时隔离构建输出，避免和 Android Studio 共用中间文件。

V2338A（API 36）已通过画笔、遮罩、迁移与训练测试。`ArkDeviceTest` 用随机测试值在独立别名下核对加密保存、重读、更换、篡改检测和清除，检查三档提示词均已打包。加 `-e arkProbe yes` 才会执行不携带密钥和媒体的 HTTPS 连接测试。实测返回 HTTP 401，说明手机能够连接方舟，模型授权另用手机上的「测试识图」检查。设备测试会中断应用，运行前请先完成当前圈选。

| 真机验收项 | 操作与预期 |
| --- | --- |
| 权限 | 冷启动无权限弹窗。拒绝拍摄后仍能回首页查看历史 |
| 方向与遮罩 | 在物体边缘放置明显干扰物。横竖拍、缩放、平移后核对笔尖是否跟手，落笔后线条保持开放，松手后闭合。预览图的圈外应为白色，圈内无笔迹 |
| 真实模型 | 分别测试三档难度，确认描述只涉及可见事实。记录耗时和失败类型 |
| 弱网与恢复 | 拔掉 USB 后用手机联网识图。断网时保存草稿，重开后手动重试，同一条探索不会重复保存 |
| 保存 | 同选单词及包含它的短语，再取消、重选、保存。强停重开后检查顺序、语境义和照片。另测空选保存 |
| 旧版兼容 | 同机启动旧版并确认原数据不变。连续进出相机 30 次，观察相机释放和内存 |

选词保存后进入训练卡，无生词时进入双语原文。整段录音保存后允许进入完成页，待评分和需补录分别显示。视频可选，授权后才生成字幕。正式复习页面、创作、AR、外教与云同步留待后续里程碑。
