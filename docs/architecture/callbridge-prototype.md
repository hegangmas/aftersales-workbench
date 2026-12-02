# 工作机通话桥接小样

本仓库用同一套 Java 进程另开手机协议端口，按跨端单源契约 [contracts/callbridge-protocol.json](../../contracts/callbridge-protocol.json) 接健康检查、WebSocket、录音上传与回拨指令；工作台页面仅走已登录的 `/api/callbridge/*`。

当前能力与业务边界：

- 没有语音转写，也不会调用大模型编造通话内容。
- 上传或挂断只生成「预建单」，或把「通话录音草稿」挂到已有未关闭工单上。
- 「确认建单」按钮可见但未接通，不会调用 `ProblemV11Service.createV11`，也不会改废弃的 `/api/problems` 写接口。
- 不替换模拟 400（`SimulatedCallCenterClient`），不提供扫码配对或手机端登录。

## 本地端口与环境变量

| 谁来连 | 地址 | 用途 |
| --- | --- | --- |
| 浏览器里的工作台 | `127.0.0.1:8788`（前端开发代理 `/api`） | 登录、绑定、来电弹屏、预建单、试听 |
| 安卓工作机（公网反代） | `http(s)://<工作台主机>/callbridge-phone` | 经 Nginx 反代转发至本机 `127.0.0.1:8000` |
| 安卓工作机（局域网直连） | `http://<电脑局域网 IP>:8000` | 仅在显式配置 `CALLBRIDGE_BIND=0.0.0.0` 时直连，不要指到 8788 |

手机协议端口默认绑定 `127.0.0.1`，与工作台端口一致，避免直接暴露公网端口。鉴权采用默认 **Fail-Closed**：未配置 `CALLBRIDGE_API_KEY` 时拒绝除 `/health` 外的手机端请求（返回 `401`），仅在本地显式开启 `CALLBRIDGE_ALLOW_ANONYMOUS=true` 时允许匿名联调。

环境变量说明：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `CALLBRIDGE_PORT` | `8000` | 手机协议端口 |
| `CALLBRIDGE_BIND` | `127.0.0.1` | 手机协议监听地址；局域网真机直连时改 `0.0.0.0` |
| `CALLBRIDGE_API_KEY` | 空 | 必填强随机密钥（默认 Fail-Closed）；配置后要求 `X-API-Key` 请求头（兼容 `apiKey` 查询参数） |
| `CALLBRIDGE_ALLOW_ANONYMOUS` | `false` | 仅本地无密钥联调时显式设为 `true`，生产/公网测试严禁开启 |
| `CALLBRIDGE_RECORDINGS_DIR` | `./data/callbridge-recordings` | 录音文件目录，不进 Git |

启动仍是 `mvn spring-boot:run`，再在 `web/` 执行 `npm run serve`。

## 阿里云共用网页端口

Nginx 共用入口已就绪：在工作台站点加载 [deploy/nginx-callbridge-phone.inc](../../deploy/nginx-callbridge-phone.inc)，手机地址填写 `http://<工作台主机>/callbridge-phone`。Nginx 仅公开该前缀下的 `/health`、`/ws`、`/api/upload` 并转至本机 `127.0.0.1:8000`（其余路径返回 `404`），网页 API 仍走 `8788`。部署时保持 `CALLBRIDGE_BIND=127.0.0.1`、配置 `CALLBRIDGE_API_KEY` 与 `CALLBRIDGE_ADVERTISED_ADDRESS`，员工在「手机配置」复制地址。

Android 版保留地址路径，HTTP 与 WS 或 HTTPS 与 WSS 成对使用，并支持配置 `X-API-Key` 请求头完成接入鉴权；局域网联调时在放开 `CALLBRIDGE_BIND=0.0.0.0` 后仍可填写 `http://<局域网 IP>:8000`。

## 把 App 指过来

1. App 的服务根地址填 `http://<工作台主机>/callbridge-phone`（或局域网直连 `http://<电脑局域网 IP>:8000`），不要带 `/api`，也不要填 `8788`；并填写与服务端 `CALLBRIDGE_API_KEY` 一致的密钥。
2. 首次安装的安卓端会自动生成唯一 `phone_xxxxxx` 设备号（避免多台工作机沿用默认 `agent_01` 互踢）；该编号是工作机编号，不是充电桩 SN。
3. 保持 App 心跳、振铃、摘机、空闲、外呼回执和 `POST /api/upload` 遵循 [contracts/callbridge-protocol.json](../../contracts/callbridge-protocol.json) 契约。`callType` 为 `incoming`、`outgoing`、`missed`。

可用下面命令确认端口健康状态（`/health` 免鉴权，受保护接口需携带 `X-API-Key`）：

```bash
curl -s http://127.0.0.1:8000/health
# {"ok":true,"timestamp":"..."}
```

## 在工作台绑定

1. 用坐席、工程师、调度或管理员登录。服务商和客户方看不到工作机入口。
2. 管理员打开顶栏「工作手机管理」，选择员工并输入 App 的工作手机编号。调度可查看清单。
3. 每名员工只绑定一台工作手机，每台工作手机只归一名员工。换机时管理员先解除旧绑定，再分配新设备。
4. 员工在顶栏「我的手机」查看分配的设备编号、是否在线和最近心跳。配置地址后，在 App 里测试连接并开始值班。
5. 解绑不删除历史录音。员工只能从设备关系访问本次绑定后入库的录音，已归属员工的录音草稿保留历史访问关系。
6. 通话中心列表与页面导出使用同一条接口数据。管理员和调度看到全部通话；坐席、工程师、质量以及其他内部角色只看到本人当前绑定之后入库的通话，加上草稿已写上自己账号的历史通话。号码在列表、导出、预建单和来电弹屏里都保持完整。服务商和客户方不能访问。

## 当前安卓协议核对

- 安卓使用 `GET /health`、`WS /ws?deviceId=`、`POST /api/upload`。线上地址由 `CALLBRIDGE_ADVERTISED_ADDRESS` 配置，员工页直接显示该值；团队页的网页主机及端口只是候选。
- 安卓业务心跳事件名是 `ping`。服务端归一为 `heartbeat`，更新电量、充电状态和待传数，同时保留已有通话阶段。
- 安卓回拨仍需手机确认。`dial_ack` 表示已交给系统电话。新版取得电话控制权限后，网页可向本人绑定的手机发送 `answer`、`hangup`，并通过手机回执及通话事件分别判断请求是否受理、状态是否变化。
- 录音文件通过 multipart 流式上传（上限 50MB，`CallBridgePhoneServlet.writeLimitedToTempFile` 流式写入临时文件防 384MB 堆 OOM），安卓额外传送 `callTimestamp`。服务端将该字段存为实际通话时间，历史缺失值显示未知，上传时间单独保留。值班期间手机只自动上传可通过通话记录及文件名唯一匹配的录音。录音去重仍按原有文件键。
- 跨端协议（受保护路径、请求头、上传字段、支持后缀、WebSocket 事件与心跳字段）以 [contracts/callbridge-protocol.json](../../contracts/callbridge-protocol.json) 为单源契约，安卓与 Java 端共用 `X-API-Key` 鉴权与 `phone_xxxxxx` 唯一设备号策略；公网正式环境升级后建议配合 HTTPS/WSS。

## 预建单怎么出现

- 来电挂断、未接，或来电/未接录音上传后，生成待确认预建单。标题是「来电待确认」或「未接来电待确认」，不会编造故障描述。
- 同一录音重复上传不会新开一条。稳定键是 `callbridge:{录音编号}`。
- 来电号码在工作台里已经有未关闭、未取消、未解决的工单时，不新开正式工单，只在该工单追加一条「通话录音草稿」处理记录，并在预建单里标成已挂接。
- 外呼默认不生成预建单。坐席可以在「最近录音」里点「生成预建单」，这仍然只是草稿。
- 试听走 `GET /api/callbridge/recordings/{id}/audio`，支持拖动（HTTP Range）。只有绑定该工作机的账号，或这条草稿的归属账号，可以听。

## 当前边界与待接入项

Nginx 共用入口、Fail-Closed 鉴权与流式落盘保护已就绪，现阶段仍严格保持「不自动建正式工单、无语音转写」边界；正式建单留待后续接到 `/api/v11/problems`。

「确认建单」仍不调用 `ProblemV11Service.createV11`。草稿没有故障发生时点，也没有故障大类；标题和描述是「来电待确认」占位，不是已确认的故障现象。桩编码可能为空，不能自行决定是否进入设备待补。已经挂到在途工单上的草稿是否再开新单，也没有确认过。这些都是正式建单的必填业务字段，不能用占位值补上。
