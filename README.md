# 思维锻造 MindForge

> 把混乱的想法，锻造成可表达的结构。
> 用 **场景 × 角色 × 结构化框架** 练「想清楚 + 说明白」，用 **苏格拉底式追问** 练「想透 + 看本质」，一键产出 **PPT 结构大纲**。双端：H5 + 微信小程序。

本仓库按 [`docs/01-PRD-思维锻造.md`](docs/01-PRD-思维锻造.md)（v0.5）与 [`docs/02-技术解决方案-思维锻造.md`](docs/02-技术解决方案-思维锻造.md)（v0.6）落地。当前为 **M1 功能闭环后端**：5 步训练全流程（含 ③ 双分支、提示阶梯、救火→微训练）、脚手架递减调档、5 维雷达成长记录、基线测/复测/迁移分、角色视角先猜后揭晓、PPT 大纲与导出、配额限流、`/ws/stream` 小程序统一流式通道、幂等回放、北极星统计，全链路可运行可验收；外部依赖（LLM/MySQL/Redis/RocketMQ/Nacos）**一律用桩/内存替身**，零外部依赖本地即可启动。

---

## 目录结构

```
.
├── docs/                      # PRD + 技术方案
├── mindforge-server/          # 后端：Java 17 + Spring Boot 3.2 (WebFlux/Reactor) 模块化单体
│   ├── mf-common              # 统一返回/异常/§5 配置门面/档位标尺/流式事件
│   ├── mf-llm                 # LLM 适配层（含 StubLlmProvider 桩）+ Prompt 模板族
│   ├── mf-scoring             # 度量统一服务：打分源 A(D1–D5) + 打分源 B(结构解析)
│   ├── mf-scenario            # 字典：5 场景 / 6 角色 / 8+5 框架
│   ├── mf-probe-script        # 分支 A 固化路径：脚本库(4条) + 步进状态机 + 达标判定
│   ├── mf-scaffold            # 脚手架递减引擎 L1/L2/L3 + 独立完成度 + 调档
│   ├── mf-train               # 核心：5 步主状态机编排 + ③ 双分支调度 + ④⑤ 流式
│   ├── mf-role-view           # 角色视角「先猜后揭晓」
│   ├── mf-ppt                 # PPT 大纲 + 结论句改写 + Markdown 导出
│   ├── mf-growth              # 5 维雷达聚合 + 穿透度分支归一(§10.1)
│   ├── mf-insight             # 穿透分析（P1）
│   ├── mf-content-safety      # 内容审核（双向，桩）
│   ├── mf-stats               # 埋点 + Holdout 分组
│   ├── mf-user / mf-auth      # 用户/配额 + 登录(桩)
│   ├── mf-admin / mf-gateway  # 运营后台(只读) + 单体内置网关(traceId)
│   └── mf-bootstrap           # 启动模块：@SpringBootApplication + WebFlux 控制器 + 内存仓储
├── mindforge-app/             # 前端：uni-app + Vue3 + TS + Pinia（H5 + 微信小程序）
└── deploy/                    # docker-compose（中间件，prod 路径）+ §17 schema.sql
```

> 三类「角色」务必区分：① 系统角色 RBAC（user/admin）② 训练角色 Persona（CIO/PM…）③ LLM 扮演角色（追问者/质疑者）。

---

## 快速开始（后端，零外部依赖）

环境：JDK 17、Maven 3.8+。

```bash
cd mindforge-server
# 编译（离线可用已缓存依赖）
mvn -o -q compile
# 打包并运行
mvn -o -DskipTests -pl mf-bootstrap -am package
java -jar mf-bootstrap/target/mindforge-server.jar
# 端口 8080；llm.provider=stub（桩，缺省启用）
```

### 端到端冒烟（③ 固化分支）

```bash
B=http://localhost:8080
# ① 新建会话（工作汇报 + 第一性原理）
SID=$(curl -s -X POST $B/api/sessions -H 'Content-Type: application/json' \
      -d '{"scenarioCode":"work_report","frameworkCode":"first_principle"}' | grep -o '"id":"[^"]*' | cut -d'"' -f4)
# ② 倒出想法（中文请用 UTF-8 文件 --data-binary @file，避免终端编码问题）
curl -s -X POST $B/api/sessions/$SID/dump -H 'Content-Type: application/json' -d '{"rawDump":"项目延期了"}'
# ③ 选固化分支 → 返回首题
curl -s -X PUT $B/api/sessions/$SID/probe/branch -H 'Content-Type: application/json' -d '{"branch":"SCRIPT"}'
# ③ 提交答案 → 达标推进/重问/降级 + 实时深度分
curl -s -X POST $B/api/sessions/$SID/probe/script/step -H 'Content-Type: application/json' -d '{"answer":"..."}'
```

全链路冒烟脚本：`node smoke.mjs`（仓库根目录，覆盖 33 项：登录/基线定档/5 步全流程/双分支组合/
幂等回放/守卫 409/微训练/配额 429/迁移分/北极星统计/WS 真实流，当前全部通过）。

### 关键接口（§18）

| 接口 | 说明 |
|---|---|
| `POST /api/auth/wx-login` `/api/auth/login` | 登录（首登 Holdout 分组） |
| `GET /api/scenarios` `/api/personas` `/api/frameworks` | 字典 |
| `POST /api/sessions`（mode=scenario/role_view/ppt/insight）· `GET /{id}` · `GET /api/sessions/me` | 会话/历史 |
| `POST /{id}/dump` | ② 倒出想法 |
| `PUT /{id}/probe/branch`（SCRIPT/AI/SCRIPT_THEN_AI）· `POST /{id}/probe/script/step` | ③ 分支A（固化走完可转 AI 补盲点） |
| `POST(SSE) /{id}/probe/ai` · `POST /{id}/probe/close` | ③ 分支B（服务端提示阶梯/5 轮收束）· 主动收束 |
| `POST(SSE) /{id}/structure` · `POST /{id}/structure/user` | ④ 按档位代劳/骨架/点评 · 用户产出（升档 gate 口径） |
| `POST(SSE) /{id}/reverse` | ⑤ 反向训练 |
| `GET/POST /{id}/firescue/micro` | 救火→30 秒微训练回看（HOLDOUT 跳过） |
| `POST(SSE) /{id}/insight` | 穿透分析（配额） |
| `PUT /{id}/step` · `POST /{id}/archive` | 步骤流转 · 归档→5 维雷达+调档 |
| `POST /{id}/role-view/guess` · `POST(SSE) /{id}/role-view/reveal` | 角色视角先猜后揭晓（换位视野度入雷达） |
| `POST(SSE) /{id}/ppt/outline` · `GET /api/ppt/{pid}/export` | PPT 大纲（配额）· Markdown 导出 |
| `POST /api/assessment/baseline` `/retest` · `GET /retest/eligibility` | 前后测（基线定初始档） |
| `POST /api/transfer` · `GET /api/me/transfer` | 迁移回填（积分激励） |
| `GET /api/me/growth` `/growth/history` `/quota` · `GET/PUT /api/me/scaffold` | 成长/配额/档位 |
| `GET /api/admin/scripts` `/api/admin/stats` | 运营：脚本评审 · 北极星/漏斗/微训练转化 |
| `WS /ws/stream` | 小程序统一流式通道（type=PROBE_AI/STRUCTURE/REVERSE/ROLE_REVEAL/PPT_OUTLINE/INSIGHT） |

流式写操作支持 `X-Idempotency-Key` 头（或 WS 消息 `idempotencyKey`）：重发不重调 LLM，按缓冲回放（§18.2）。

---

## 快速开始（前端）

环境：Node 18+。需联网安装 uni-app 依赖。

```bash
cd mindforge-app
npm install
npm run dev:h5          # H5，默认 5173，已配置 /api 代理到 8080
npm run dev:mp-weixin   # 微信小程序（用微信开发者工具打开 dist/dev/mp-weixin）
```

页面：首页 / 场景训练（5 步向导）/ 角色视角 / PPT / 成长 / 登录 / 基线测 / 归档。
关键组件：`StepBar` `DepthMeter` `BranchPicker` `ScaffoldBadge`，流式统一封装 `useStream()`（H5→SSE，小程序→`/ws/stream` 待服务端 WS 就绪）。

---

## 当前实现 vs 桩/替身

| 能力 | M1 现状 |
|---|---|
| LLM（追问/评分/结构化/角色/PPT/反向/穿透/微训练） | **StubLlmProvider** 确定性启发式；接真实厂商换 `LlmProvider` 实现即可 |
| 数据存储 | **内存仓储/内存替身**（会话/成长/前后测/配额/幂等缓冲/档位态）；切 MySQL 见 `deploy/sql/schema.sql` |
| 缓存/MQ/配置中心 | 未接（§5 参数走 `application.yml`，对应生产 Nacos 热更；配额/幂等内存版对应生产 Redis Lua） |
| 内容审核 | 关键词桩（§21.1 同步/异步边界已在代码注释标注） |
| 小程序流式 `/ws/stream` | **已通**：单 WS 端点按 type 路由全部流式消息，与 SSE 共用 `StreamFlows` 业务层 |
| 闭环编排 | **已通**：基线定档→训练→归档写 5 维雷达→连续达标/吃力调档；救火→微训练（HOLDOUT 跳过）；北极星剔除救火 |
| 一致性/效度验收（§7.3/§7.4 校准集回归） | 门槛参数已配置化，校准集生产与回归流水线随 M2（依赖人工标注） |

---

## 设计落点速查

- **③ 双分支**：分支 A 规则驱动状态机（`mf-probe-script`，LLM 只评分不出题）；分支 B 苏格拉底式（`mf-train/ProbeAiService`）。retry↔hintLadder 映射定死（§6.1）。
- **唯一打分入口**：所有「打分」只经 `mf-scoring`（打分源 A D1–D5 / 打分源 B 结构解析），禁止二次拍分（§4.1.5/§8）。
- **脚手架递减**：`mf-scaffold`，独立完成度跨步骤加权、升档不自锁（§9.4）。
- **穿透度归一**：`mf-growth/PenetrationNormalizer`，固化/AI 各自归一再合并（§10.1）。
- **5 步主状态机**：`mf-train/StepStateMachine`，白名单跃迁，非法返回 409；⑤ 反向训练 M1 必含。

> 注：技术方案目标 JDK 21，本地按 JDK 17 落地（WebFlux/Reactor 完全可用），生产可平滑切换。
> 父 POM 未用 `spring-boot-starter-parent`（离线 .m2 未缓存其 pom），改 import `spring-boot-dependencies` BOM，效果等价。
