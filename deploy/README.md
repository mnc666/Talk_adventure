# 拾语味 M2 内测部署

这是待部署的单机方案。所有服务先在隔离环境试跑。真实的域名、证书、供应商授权、费用上限和主机资源仍需逐一核实。没有连接现有 ECS，也没有修改 DNS。

## 上线前核查

- 确认计划使用的 API 子域名、已有解析记录、证书申请和续期方式、域名接入与 App 备案状态。手机和管理端共用一个域名。
- 查看现有主机架构、空闲内存、磁盘、带宽、高峰负载、Docker Compose 版本和占用端口。备份已有服务配置。如果已有 HTTPS 入口，先为其设计独立路由，不同时启动占用 443 的 edge。
- 模板仅将 TCP 443 暴露给宿主机，Caddy 通过 TLS-ALPN 验证域名。确认没有挡住域名验证的中间代理。管理员需从可信来源访问。对外只开放 `/v1/*` 和 `/health`，管理页另受来源范围和 Identity 双重限制。数据库、内部适配器、Kestrel 不映射主机端口。不要发布旧调试服务。
- 为网关与入口配置未被现有 Docker 网络或主机路由占用的独立网段。入口的固定地址必须与网关信任的代理一致。保留 `X-Forwarded-For` 和 `X-Forwarded-Proto` 的单跳转发。若复用现有入口，重新核对代理信任边界和管理页来源限制。

## 构建与配置

从仓库根目录在开发机或 CI 构建与目标 CPU 匹配的镜像。保留版本标签和镜像摘要，在主机上部署时仅拉取已确认的版本。

```sh
docker build -f deploy/Gateway.Dockerfile -t "$GATEWAY_IMAGE" .
docker build -f deploy/Adapter.Dockerfile -t "$ADAPTER_IMAGE" .
```

在部署目录放置 `compose.yaml`、`Caddyfile` 和本机独立维护的 `.env`。变量值由实际部署决定。

| 变量 | 如何填写 |
| --- | --- |
| API_DOMAIN | 已核实的 API 主机名，不含协议、路径和端口 |
| ADMIN_CIDR | 管理员固定出口 IP 对应的可信 CIDR，可用单个地址的 /32。不要开放给全部来源 |
| GATEWAY_IMAGE、ADAPTER_IMAGE | 两个已验证的不可变镜像引用 |
| QUOTA_ZONE | 新建内测者的计量时区，默认 Asia/Shanghai。已有策略保留自己的时区 |
| REVISION_LIMIT | 每条字幕可手动重译的次数，默认 10。首次翻译不计入 |
| ENTRY_SUBNET、EDGE_IP | 默认 172.30.43.0/28 与 172.30.43.2。若冲突需同时调整 |

`deploy/secrets/` 每个文件只保存对应值，无多余空行。仅给所需容器账号读取权限。按 Compose 的文件挂载方式核对实际 UID、GID 和读取权限。密钥文件和 `.env` 不进镜像和 Git，不在日志中打印。先在独立环境验证权限。

| 文件名 | 作用 |
| --- | --- |
| DbPassword | PostgreSQL 独立强密码，供数据库、迁移和网关使用 |
| AdapterSecret | 网关和内部服务的共享认证值。使用至少 32 字节随机数编码成可打印字符 |
| AdminPassword | 首次创建 admin，至少 14 字符且含大小写、数字和符号。修改文件不会重置已创建账号的密码 |
| ARK_API_KEY | 仅供内部适配器使用，需具备 doubao-seed-evolving 的调用权限 |
| XFYUN_ISE_APP_ID、XFYUN_ISE_API_KEY、XFYUN_ISE_API_SECRET | 英文评测 |
| XFYUN_ASR_APP_ID、XFYUN_ASR_API_KEY、XFYUN_ASR_API_SECRET | 音轨转写 |
| XFYUN_ITS_APP_ID、XFYUN_ITS_API_KEY、XFYUN_ITS_API_SECRET | 英译中 |

模板引用的秘密文件都需要存在。某项尚未开通时可以在隔离环境保留对应空文件，相关能力会返回暂不可用。正式内测前应按计划开通并实测。禁止使用假评分放行。

## 启动与检查

进入部署目录。以下命令仅供已核实资源、接入与恢复点后执行。首次使用先在隔离环境按顺序检查。

```sh
docker compose config --quiet
docker compose pull
docker compose up -d --wait database adapter
docker compose up -d api
docker compose ps -a
```

确认数据库就绪、一次性 `migrate` 任务以 0 退出、API 正常启动。先核实数据库备份可以在隔离库还原。只在入口与 DNS 获准切换后启动 `docker compose up -d edge`。访问 `https://你的域名/health` 验证 HTTPS 和数据库。健康检查不会调用收费服务。用受限来源打开 `/admin/login`，其他来源应无法访问管理页。

| 管理入口 | 操作 |
| --- | --- |
| /admin | 按人员标识发码，每次 1～50 人，分别填写识图、评测、字幕每日上限。未使用的码 7 天过期，明文仅在发放时显示 |
| /admin/devices | 将旧安装停用或重置后生成新码。保留当日已用量。旧手机的学习文件不迁移 |
| /admin/usage | 查看预占、已用量、上限和最近异常。改额不清零历史。0 表示暂停对应能力 |

在 Android Gradle 用户配置中指定 `englishwei.url=https://实际域名/`，重新构建。按[手机验收表](../englishwei/docs/M2-XFYUN.md)和[本地验证记录](../checks/README.md)执行验证。分别用 Wi-Fi、移动网络验证电脑关机后的完整流程。

## 存储、负载与回滚

- `dbdata` 保存 PostgreSQL，`protection` 保存会话和临时结果保护用的密钥，`certificates` 保存证书。定期将数据库和密钥分开加密备份到主机以外，限制读取。数据库与保护密钥需匹配还原。禁止通过删除卷回滚。
- 后台加密保存可重放的任务结果，读取期限 24 小时，后台周期清理。转写订单凭据在处理时加密保留。服务未保存原照片、录音、视频。供应商的数据处理和计费以实际账号协议为准。用户撤回授权会使未完成的关联任务失效，已转交的请求无法保证撤回。
- 先测空载 10 分钟，再用模拟响应测试 1、2、4 个会话，记录各阶段内存、连接、任务积压、P95 延迟和错误。长音频上传并发先限制为 1。可用内存接近 400 MiB 时预警，出现持续交换、OOM、重启或积压无法恢复时停止加压。这里的容器限制是试验值，未确认 2 GiB 实例的承载人数。
- 升级前保存当前镜像摘要、数据库备份及版本。回滚优先切回兼容当前数据结构的旧镜像。不要把 Room v3 用户库交给只认识 v2 的旧 APK，不要卸载仍有学习记录的应用。
