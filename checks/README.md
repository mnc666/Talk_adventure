# M2 本地验证

从仓库根目录执行。使用本地 JDK 17、Gradle 8.9、SDK 35、Python 3.11、.NET SDK 10.0.404 和临时 PostgreSQL 16。测试不需要真实供应商密钥。

## 编译和离线检查

```powershell
python -m pip install -r checks/requirements.txt
python -B -m unittest discover -s backend -v
.\gradlew.bat :englishwei:assembleDebug :englishwei:assembleDebugAndroidTest :englishwei:testDebugUnitTest
python -B checks/test_room_sql.py -v
python -B checks/test_packaging.py -v
Set-Location gateway
dotnet restore --locked-mode
dotnet build --no-restore -c Release
```

如果 Gradle 使用隔离输出目录，将 `ENGLISHWEI_BUILD` 指向实际模块 build 目录。SQLite 测试从 `generated` 读取 Room 生成的迁移语句，按 v1、v2 模式建内存库并填入样本，执行后与 v3 表结构、索引、外键逐项比对。打包测试检查常规 Debug 包、提示词相对路径、Compose 端口与密钥分配。它不启动容器。

## PostgreSQL 集成测试

1. 只使用全新的本地测试库和独立测试账号。测试会发码、换机、改额度、改变自己创建的测试流水日期。请勿连接业务库。准备 `PGHOST=127.0.0.1`、`PGPORT`、`PGDATABASE`、`PGUSER`、`PGPASSWORD`。所有进程使用同一组测试配置。
2. 通过测试进程环境提供 `ConnectionStrings__Beta` 对应同一数据库、`AdminPassword` 对应首次创建的测试管理员、`AdapterSecret` 对应至少 32 个字符的随机值，以及 `KeyPath` 对应仓库外独立空目录。不要向测试进程提供任何真实服务密钥。
3. 设置 `ASPNETCORE_ENVIRONMENT=Development`、`ASPNETCORE_URLS=http://127.0.0.1:51387`、`AdapterUrl=http://127.0.0.1:51388/`、`BETA_TEST_PORT=51387`。如有端口冲突，同时调整对应的客户端和服务端变量。测试使用本机回环地址，手机常规包仍要求 HTTPS。
4. 进入 `gateway` 后执行 `dotnet bin/Release/net10.0/EnglishWei.dll --migrate`。安装同代 EF 工具后可执行 `dotnet ef migrations has-pending-model-changes --no-build -c Release`。
5. 从仓库根目录另开终端运行 `python -B -m uvicorn checks.fake_adapter:app --host 127.0.0.1 --port 51388 --no-access-log`。该样本进程仅放在测试环境。请确认 `AdapterUrl` 指向它。
6. 在 `gateway` 目录运行 `dotnet bin/Release/net10.0/EnglishWei.dll`，确认 `/health` 返回 200。开发模式下 `/openapi/v1.json` 返回契约。若接口有意变更，用对应的本地响应更新 `gateway/openapi.json` 后复核差异。
7. 仅在隔离配置确认后，为测试进程设置 `BETA_FIXTURE_ONLY=1`，从仓库根目录执行以下命令。重复快速运行可能触发激活的每分钟限流。

```powershell
python -B checks/test_beta.py -v
python -B checks/test_accounting.py -v
```

## 设备与云端验收边界

`checks/android/BetaFlowDeviceTest.kt` 和同目录的 `LocalModeDeviceTest.kt` 是独立 QA 应用的附加测试源。常规 APK 不加载它们。该用例限定测试 ID `com.englishwei.app.betaqa`、仅测试包信任的本地证书及两份临时样本邀请码。不要在原应用、生产服务或真实邀请码上运行。设备测试须先确认安装，不能清除用户原应用的数据。

用全新安装的测试包先单独运行 `LocalModeDeviceTest`，保持屏幕解锁，核对本机选择、两份说明和未主动下载时的模型状态。随后运行 `BetaFlowDeviceTest`，测试服务仅使用本机样本，保持设备有可用网络以便 WorkManager 恢复待办。测试检查拒绝授权时的网络拦截、旧任务失效、重新开启后自动补评、本机录音不补传、额度及换绑隔离。两项都不使用真实供应商或真实学习记录。

| 产品验收 | 本地验证范围 | 还需实测 |
| --- | --- | --- |
| A01、A02 | 单码竞争、重复激活、撤销、调额、旧会话拒绝、换机保留用量 | 两部实体手机，电脑关机，移动网络与 Wi-Fi 分别完成激活及实际服务调用 |
| A03～A06 | 识图样本校验、训练与手写规则、Room 模式升级、讯飞字段解析 | 真实正确、错读、漏音和静音样本，退到后台及进程退出后续练，短语与整段跟读 |
| A07 | 10 个并发请求竞争 1 个名额、同一请求重放、原预占日结算、未知订单防重复提交 | 三类限额在手机跨日及断网恢复后的调度，照片只手动重试 |
| A08、A09 | 单视频授权版本、订单归属、撤销、局部重译、旧修订结果失效 | 真实视频的音轨、时间轴、人工修订、重启回显及离线撤回 |

本地数据库还原只用于检验测试数据的一致性。正式内测前还应在隔离环境演练加密备份和密钥恢复，并按[部署说明](../deploy/README.md)核对目标主机负载。
