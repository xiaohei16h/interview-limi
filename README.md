# interview-remote

远程面试题模板项目。

最小可运行的物流服务，提取自 `ps.logic.logistics.service.LogisticsService` 的 4 个核心方法（`allocateTrackNumber` / `allocateLabel` / `calcShipFee` / `checkAuth`），用 Spring Boot REST 暴露 RPC 入口。

## 技术栈

- Java 21 + Spring Boot 3.3.13
- Spring Data JPA + H2 文件数据库（持久化到 `./data/logistics.mv.db`）
- 单模块 Maven
- JUnit 5 + TestRestTemplate（RPC 集成测试）

## 运行

```bash
# 编译 + 跑全部测试
mvn clean test

# 启动应用
mvn spring-boot:run
```

启动后服务监听 `http://localhost:8080`，H2 console 在 `http://localhost:8080/h2-console`（JDBC URL: `jdbc:h2:file:./data/logistics`，用户 `sa`，无密码）。

## 4 个 RPC 接口

```bash
# 1. 申请运单号
curl -X POST http://localhost:8080/rpc/logistics/allocateTrackNumber \
  -H 'Content-Type: application/json' -d '{"channelId":1}'
# => {"trackNumber":"CN0001"}

# 2. 创建面单
curl -X POST http://localhost:8080/rpc/logistics/allocateLabel \
  -H 'Content-Type: application/json' -d '{"trackNumber":"CN0001"}'
# => {"labelUrl":"https://demo.local/labels/CN0001.pdf"}

# 3. 预估运费
curl -X POST http://localhost:8080/rpc/logistics/calcShipFee \
  -H 'Content-Type: application/json' \
  -d '{"channelId":1,"weightGram":300,"targetCountry":"US"}'
# => {"success":true,"fee":8.50,"currencyCode":"USD","code":"0"}

# 4. 检查授权
curl -X POST http://localhost:8080/rpc/logistics/checkAuth \
  -H 'Content-Type: application/json' \
  -d '{"authJson":"{\"appKey\":\"demo\",\"appSecret\":\"s3cret\"}"}'
# => {"result":true}
```

## 数据模型

3 张表。`schema.sql` 只建表;所有 seed 数据由 provider 自带:

| 表 | 用途 | seed 来源 |
|---|---|---|
| `logistics_channel` | 物流商 + 鉴权信息 | 每个 `LogisticsProvider.defaultChannels()` 自带种子。已注册的 channelId 列表运行 `scripts/new-provider.sh --list` 即可查看（权威来源:[`LogisticsChannelIds.java`](src/main/java/com/example/logistics/provider/LogisticsChannelIds.java)） |
| `track_number_pool` | 运单号池 | Pattern A 池模式 (ChinaPost/EMS/Royal Mail/Canada Post/...):`@EventListener` 启动时按 `TRACKING_PREFIX + 序号` 批量预填,id 取 `CHANNEL_ID * 1000 + i` 避免跨 carrier 冲突。Pattern B/C 注册模式:`@Transactional allocateTrackNumber` 运行时写入,id 取 `TrackNumberPoolIds.generateRegistryId()` |
| `ship_fee_rule` | 运费规则 | Pattern A 在 `@EventListener` 里按 `SUPPORTED_COUNTRIES × 3 weight bands` 全量 seed (TreeSet 保证 id 跨 JVM 确定);Pattern B/C 不写这张表,calcShipFee 直接走代码内置费率或上游 API |

> 想知道当前注册了哪些物流商? `scripts/new-provider.sh --list` 打印的是代码中的权威 channelId 表 —— 不要去信 README 里的硬编码列表。

## 重置数据库

H2 文件模式跨重启保留 `allocated` 状态。要重置：

```bash
rm -rf ./data && mvn spring-boot:run
```

## 项目结构

```
src/main/java/com/example/logistics/
├── LogisticsApplication.java
├── controller/LogisticsController.java                  # 4 个 POST /rpc/logistics/*
├── service/
│   ├── LogisticsService.java                            # 对外接口（4 个方法）
│   └── DefaultLogisticsService.java                     # router，按 channel 路由到 provider
├── provider/                                            # ← 物流商扩展点
│   ├── AGENTS.md                                        # 新增 provider 的单一信息源
│   ├── LogisticsProvider.java                           # provider 契约
│   ├── LogisticsResultCode.java                         # 状态码常量
│   ├── AuthJsons.java                                   # auth_json 解析工具
│   ├── ChannelSeed.java                                 # defaultChannels() 返回类型
│   ├── TrackNumberPoolIds.java                          # 注册模式 row-id 生成器
│   ├── LogisticsChannelInitializer.java                 # 启动时写入缺失 channel
│   ├── LogisticsChannelIds.java                         # channelId 权威表(--validate 检查这个和 AGENTS.md 同步)
│   ├── _template/, _template_pool/, _template_http/     # new-provider.sh 用的 Pattern B / A / C 模板
│   ├── chinapost/, ems/, ...                            # Pattern A 池模式 (跑 --list 看权威清单 + #ctry)
│   ├── usps/, yto/, ...                                 # Pattern B 本地生成注册模式
│   └── dhl/, fedex/, ...                                # Pattern C HTTP 模式
├── dto/{TrackNumber, Label, CalcContext, CalcResult}.java   # records
├── exception/LogisticsException.java                    # @ResponseStatus(409)
├── entity/{LogisticsChannel, TrackNumberPool, ShipFeeRule}.java
└── repository/*Repository.java                          # Spring Data JPA
```

## 新增物流商

完整契约+检查清单见 [`src/main/java/com/example/logistics/provider/AGENTS.md`](src/main/java/com/example/logistics/provider/AGENTS.md)。

**最快路径(一行命令,带自动验证 + JSON)**:

```bash
# 先看注册了啥、下一个空闲 channelId 是多少(支持 --json 给 agent 管道用):
scripts/new-provider.sh --list --json   # 含 trackingPrefix + countryCount 的 survey table

# Pattern A (预填池,vendor 提前批量发的运单号):
scripts/new-provider.sh --name india_post --pattern A \
                        --country IN,US,GB,DE,AE --tracking-prefix IP --verify

# Pattern B (本地生成运单号,无 HTTP):
scripts/new-provider.sh --name yto --pattern B --country CN --verify

# Pattern C (HTTP carrier — Client 接口 + fake/http 分离):
scripts/new-provider.sh --name aramex --pattern C \
                        --country US,GB,AE --tracking-prefix ARX \
                        --api-key-header X-Aramex-Api-Key --verify

# Agent 的 canonical loop(每步都支持 --json):
scripts/new-provider.sh --list --json                # 探测
scripts/new-provider.sh --name X --pattern <A|B|C> --verify --json  # 脚手架+验证
scripts/new-provider.sh --todos X --json             # 剩余 TODO 队列(Pattern A/C 默认 0)
scripts/new-provider.sh --quick-test X --json        # ~5s 单 carrier 测试
scripts/new-provider.sh --ready X --json             # 合成门:todos==0 + validate + test
scripts/new-provider.sh --ready --all --json         # 仓库级 CI gate

# 仅当 providerCode ≠ upper-cased 包名时才显式传 --code:
scripts/new-provider.sh --name j_and_t --code JNT --pattern C --verify
```

`--verify` 会在脚手架成功后自动跑 `scripts/verify.sh`(channelId 注册一致性 + 干净构建 + 第二次跑确保 seed 幂等)—— 脚本退 0 就拿到了"可合并"的绿色信号。

脚本会复制对应模板、跨文件一致替换 token、自动注册 channelId 到 `LogisticsChannelIds.java` +
`provider/AGENTS.md` 表格、剥掉过期 TODO、(Pattern C) 写 `logistics.<name>` 段到 `application.yml` 和
`application-test.yml`、(Pattern C) 自动派生 `API_KEY_HEADER` 和 `https://api.<slug>.example.local`
默认值,使 Pattern A/C 脚手架**落地即 0 TODO** —— `--ready --json` 一次返回 `ready:true`。Pattern B
保留 3 个真实业务逻辑 TODO(运单号格式、真实 carrier 调用、运费表)需要 carrier-specific 填写。

`--validate` 在 channelId 注册检查之外,还会对所有 carrier 走一遍 tracking-prefix collision warning
(stderr,不阻塞 exit),agent 引入 prefix 冲突会立刻看到。

**手工路径(同样支持)**:

1. 在 `provider/<yours>/` 创建一个类实现 `LogisticsProvider`,加 `@Component`
2. 4 个核心方法 + `providerCode()` 唯一码 + `defaultChannels()` 返回种子 channel
3. 用 `LogisticsResultCode` 常量 + `AuthJsons.parse(...)` 工具,不要自己写
4. 复制 `UspsProviderIntegrationTest` 改成自己的,继承 `BaseProviderRpcTest`
5. `rm -rf ./data && mvn clean test`

不需要改 `DefaultLogisticsService`、`schema.sql`、controller 或任何 DTO。

> **关键约定**:`LogisticsChannel.providerCode` 必须与你 `providerCode()` 返回值完全一致。router 用这个字段查找 provider Bean。
