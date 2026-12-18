# Docker Compose 部署（单体版）

目标：用 Docker Compose V2 快速搭建一套可登录的体验环境，了解各组件之间的依赖关系。

包含：`yudao-server` 后端、前端 Nginx、MySQL、Redis。仅用于本机体验与测试，默认只有宿主机可访问。上线不要直接暴露此 HTTP 入口；参考[安全上线验收](../../docs/security/mxcloud-release.md#发布前安全验收)。

## 文件列表

```text
script/docker-compose
├── README.md
├── docker-compose.yml       <-- 编排文件，相对路径均相对于本目录
├── .env.example             <-- 环境变量示例，复制为 .env 后修改
├── .gitignore               <-- 忽略 .env、web/dist/
├── nginx
│   └── default.conf         <-- 静态资源、history 回退、/admin-api、/app-api、/infra/ws 反向代理
└── web
    └── dist                 <-- 需自行放入前端打包产物（不随仓库提供）
```

| 服务 | 镜像 | 说明 |
| --- | --- | --- |
| `mysql` | `mysql:8.4` | 空卷首次启动按编号导入基线及商城 SQL（基线已含 Quartz），数据卷 `yudao-boot_mysql-data` |
| `redis` | `redis:7.4-alpine` | 开启密码与 AOF，数据卷 `yudao-boot_redis-data` |
| `yudao-server` | `yudao-server:${IMAGE_TAG}` | 由 `yudao-server/Dockerfile` 构建，端口 48080，只在 Compose 网络内访问 |
| `web` | `nginx:1.28-alpine` | 仅映射宿主机 `127.0.0.1:${WEB_PORT}`（默认 8080） |

容器之间通过服务名（`mysql`、`redis`、`yudao-server`）访问。MySQL、Redis、后端默认不映射到宿主机，不会与本机已有的 3306、6379、48080 冲突；需要时取消 `docker-compose.yml` 中对应 `ports` 的注释。

如需在别的设备测试，使用受控的 SSH 隧道或专用开发入口，不建议将回环绑定改成全网监听。正式环境需要独立的 TLS 入口和可信代理配置，这里的 Nginx 会覆盖未经信任的转发头。

## 前置条件

- Docker Engine + Docker Compose V2.20.2 及以上（`docker compose version` 可查看）
- JDK 17、Maven（与源码根 `pom.xml` 的 `java.version` 一致）
- 已按前端项目的部署说明完成打包

## 1. 打包后端

在**源码根目录**执行：

```shell
mvn clean package -pl yudao-server -am -Dmaven.test.skip=true
```

产物为 `yudao-server/target/yudao-server.jar`，`docker compose build` 时由 `yudao-server/Dockerfile` 复制进镜像。

## 2. 准备前端产物

前端是独立仓库，这里不构建前端源码。打包前确认前端生产环境配置：

- 浏览器访问地址使用 Nginx 的同源地址，例如 `http://localhost:8080`，不要写 `yudao-server`、`127.0.0.1:48080` 等容器名或后端端口
- API 路径为 `/admin-api`：`yudao-ui-admin-vue3` 为 `.env.prod` 的 `VITE_BASE_URL` + `VITE_API_URL`；`yudao-ui-admin-vben` 为 `apps/web-*/.env.production` 的 `VITE_BASE_URL`、`VITE_GLOB_API_URL`
- 前端 `VITE_APP_CAPTCHA_ENABLE` 与 `.env` 中的 `YUDAO_CAPTCHA_ENABLE` 一致

将打包产物目录中的内容（包含 `index.html`）复制到 `script/docker-compose/web/dist/`，在**源码根目录**执行：

```shell
mkdir -p script/docker-compose/web/dist
cp -R /path/to/前端打包产物目录/. script/docker-compose/web/dist/
```

例如 `yudao-ui-admin-vue3` 执行 `pnpm build:prod` 后为 `dist-prod`；`yudao-ui-admin-vben` 执行 `pnpm build:antd` 后为 `apps/web-antd/dist`。

## 3. 配置环境变量

```shell
cd script/docker-compose
cp .env.example .env
```

按需修改 `.env`，至少替换 `MYSQL_ROOT_PASSWORD`、`MYSQL_PASSWORD`、`REDIS_PASSWORD` 三个示例密码。

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `WEB_PORT` | `8080` | 前端访问端口 |
| `IMAGE_TAG` | `local` | 后端镜像 tag |
| `MYSQL_DATABASE` | `ruoyi-vue-pro` | 数据库名 |
| `MYSQL_ROOT_PASSWORD` | 示例值 | MySQL root 密码，仅供初始化与运维使用 |
| `MYSQL_USER` / `MYSQL_PASSWORD` | `yudao` / 示例值 | 应用使用的账号，只拥有 `MYSQL_DATABASE` 库权限 |
| `REDIS_PASSWORD` | 示例值 | Redis 密码 |
| `SPRING_PROFILES_ACTIVE` | `dev` | 后端 profile |
| `JAVA_OPTS` | `-Xms512m -Xmx512m ...` | JVM 参数 |
| `YUDAO_CAPTCHA_ENABLE` | `true` | 是否开启登录验证码 |

后端的数据库（主库 `master`、从库 `slave`）、Redis 连接，由 `docker-compose.yml` 通过环境变量覆盖 `application-dev.yaml` 中的 `127.0.0.1` 等地址；其余配置仍使用 `application.yaml`、`application-dev.yaml`。

## 4. 构建并启动

以下命令均在 `script/docker-compose` 目录执行：

```shell
# 检查配置（变量缺失会直接报错，校验模式不打印展开的环境变量）
docker compose config --quiet

# 构建后端镜像并启动
docker compose up -d --build

# 查看状态与日志
docker compose ps
docker compose logs -f yudao-server
```

首次启动时 MySQL 需要导入 SQL，`yudao-server` 会等到 MySQL、Redis 健康检查通过后再启动。日志出现 `Started YudaoServerApplication` 后访问：

- 管理后台：http://localhost:8080 （`WEB_PORT` 修改后对应调整）

## 5. 更新

```shell
# 后端：回到源码根目录重新打包，再回到本目录重建、重启
cd ../..
mvn clean package -pl yudao-server -am -Dmaven.test.skip=true
cd script/docker-compose
docker compose up -d --build yudao-server

# 前端：清空 web/dist/ 内的文件（保留 dist 目录本身）后复制新产物，再重启 web；修改 nginx/default.conf 后同样执行
rm -rf web/dist/*
cp -R /path/to/前端打包产物目录/. web/dist/
docker compose restart web
```

如需回滚，可在打包前修改 `.env` 的 `IMAGE_TAG`，保留旧 tag 的镜像。

## 6. 停止与数据

```shell
# 停止并删除容器，保留数据卷
docker compose down
```

**不要执行 `docker compose down -v`**，它会删除 `yudao-boot_mysql-data`、`yudao-boot_redis-data` 数据卷，数据库内容将全部丢失。

## 数据库初始化说明

- SQL 只在 `mysql-data` 数据卷为空（首次启动）时执行一次；之后修改 SQL 文件、`.env` 中的 `MYSQL_*` 账号密码，都不会作用于已有数据库。
- 存量库先备份，在目标库执行一次 `sql/mysql/upgrade-admin-theme.sql`（可重跑），确认 `system_users.theme_preference` 为允许 NULL 的 VARCHAR(255)，再更新服务和管理端。无需删除卷。回退应用时保留该列。
- 唯一首装清单为 `docker-compose.yml` 中挂到 `/docker-entrypoint-initdb.d/` 的文件，按目标文件名升序执行。01 基线已含 11 张 Quartz 表，**不能再执行 quartz.sql**；02–07 创建语言设置及 20 个 JSON 字段；08–09 创建 SKU 库存流水、唯一索引及运营菜单；10 增加退件质检的合格数量列；11 增加管理账号主题列。新库无需另跑升级命令，也不要把整个 SQL 目录挂进初始化目录。
- 健康检查使用应用账号执行只读 `mysql-ready.sql`，除 MySQL 可连接外还要求上述表、字段、索引、菜单和子权限存在。角色授权仍需管理员分配。MySQL 与 Redis 均健康后才启动后端。
- 首装验证请使用未占用的新项目名（下面的 `-p` 参数须始终保持一致），先仅启动依赖。最后一条应只输出 `1`：

```shell
docker compose -p mall-fresh-check config --quiet
docker compose -p mall-fresh-check up -d --wait mysql redis
docker compose -p mall-fresh-check exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql -h 127.0.0.1 -u "$MYSQL_USER" -BN "$MYSQL_DATABASE" < /opt/mysql-ready.sql'
```

- 输出 0、NULL 或报错时先检查 `docker compose -p mall-fresh-check logs mysql`。已有卷不会自动补齐结构；保留原卷，先备份并核对差异，再应用缺失的增量。已有商城库部署本批代码前，单独执行 `sql/mysql/upgrade-trade-after-sale-inspection.sql`（可重复执行）；不回填历史未分级记录，历史低额未完结售后须按原金额人工对账。半初始化的测试卷不要直接重放基线，请换未占用的新项目名验证。已完成初始化后，正常重启同一项目不会重复导入。
- 使用外部 MySQL 时：仅对新空库按上述清单顺序导入，以应用账号运行 `mysql-ready.sql` 确认返回 1 后，删除 `docker-compose.yml` 中的 `mysql` 服务及 `yudao-server` 对它的 `depends_on`，并把 `SPRING_DATASOURCE_DYNAMIC_DATASOURCE_MASTER_*`、`SLAVE_*` 改为外部地址；容器内的 `127.0.0.1` 指向容器自身，不是宿主机。

## 其他分支同步替换点

本目录按 JDK 17 + Spring Boot 3.x 分支编写。同步到其他分支时，只需替换：

| 分支 | 后端 Dockerfile 基础镜像 | Redis 环境变量前缀 |
| --- | --- | --- |
| JDK 8 + Spring Boot 2.x | `eclipse-temurin:8-jre` | `SPRING_REDIS_*`（`spring.redis.*`） |
| JDK 17 + Spring Boot 3.x | `eclipse-temurin:17-jre` | `SPRING_DATA_REDIS_*`（`spring.data.redis.*`） |
| JDK 25 + Spring Boot 4.x | `eclipse-temurin:25-jre` | `SPRING_DATA_REDIS_*`（`spring.data.redis.*`） |

并核对该分支 `yudao-server/src/main/resources/application-*.yaml` 的数据源、Redis 配置项与 `sql/mysql` 下的 SQL 文件名。


### 下单重试与升级
- 新装 Compose 自动建 `trade_order_create_request`；存量库先备份并执行
  `sql/mysql/upgrade-trade-order-create-request.sql`（可重跑），再同时发布服务与支持
  `clientRequestId` 的商城端；旧客户端需要更新，不允许绕过。
- 成功请求记录与订单同事务提交。不要定期删除请求记录，否则旧请求重试可能重新创建订单。

### 示例支付入口
示例支付、退款、提现转账及示例回调默认不注册，不影响正式支付。只允许在本地开发时以
单一 `local` profile 和显式配置 `yudao.pay.demo.enabled=true` 同时开启。禁止使用真实商户
凭据；任何非 local 或 mixed profile 即使误配开关也不会注册。关闭时后台动态菜单隐藏此示例，
不会删除数据库示例菜单、支付应用或历史记录。

### 商城关键流程通知
- 存量实例先备份并执行 `sql/mysql/upgrade-system-notify-template-recipients.sql` 和
  `sql/mysql/upgrade-trade-lifecycle-outbox.sql`，然后更新服务。新卷由初始化顺序执行。
- 在站内信模板配置商家接收角色；没有可用角色及有效账户时不广播。示例
  `trade_lifecycle_auto_delivery_failed_admin` 必须配置角色，并在支付业务配置环境添加
  `yudao.trade.lifecycle.auto_delivery_failed.admin.email`（已有邮件模板编码）。
- 付款、退款可为买家按需配置 `yudao.trade.lifecycle.order_paid.buyer.email`、
  `yudao.trade.lifecycle.after_sale_refunded.buyer.sms`；不存在模板不启用。
  收件地址用账户已配置资料，不从订单收件信息取手机号。
- 自动寄件告警 `SUBMITTED` 是进入邮件队列，不表示投递；检查邮件发送日志。
  快递下单结果未知且 30 分钟仍未取得任务号时，调度任务会按原寄件日志发起一次人工核对通知，不会重新寄件。
  通知状态 `UNKNOWN` 不自动重发；本地处理耗尽重试的 `FAILED` 可人工补发；`BLOCKED` 代表配置或收件资格不完整，可修正后重试。


## 多租户商城应用与页面装修

详见 [多应用租户方案](../../docs/mall/multi-app-tenant-design.md)。新空卷会自动装载 17、18、19 号脚本；已有卷或外部数据库先备份，按编号核对并仅补执行缺失的脚本：17 `sql/mysql/upgrade-promotion-mall-app.sql`、18 `sql/mysql/upgrade-mall-multi-app-menu.sql`、19 `sql/mysql/upgrade-trade-mall-app-payment.sql`。确认 `mysql-ready.sql` 输出 1，再按[商城支付绑定说明](../../docs/mall/mall-app-payment-binding.md)核对渠道和回调地址，不要删卷重建。菜单脚本不分配新权限，由平台管理员在租户套餐及角色中按需分配。旧装修数据和原有订单不自动迁移。

管理端导航统一为「商城 → 营销中心 → 商城装修」。新空卷自动装载 25 号脚本 `sql/mysql/upgrade-mall-decoration-menu-labels.sql`，已有库可在执行上述多应用菜单脚本后按需补跑。25 号仅更新原菜单名称，便于平台管理员核对权限，不修改父级、菜单/权限编号、角色或租户套餐。导航归类由管理端完成，未补跑也不影响权限与访问。

同租户应用共享商品及交易数据，装修、独立页面按应用发布。先在管理端发布，再启用对应商城端入口；旧商城端仍使用原租户装修。首次上线不要将新应用连接到其他 AppID 的微信登录或支付凭据。

## 商城数据库字段注释

新装库在建表和添加字段时就带有中文注释。已有卷请先备份，确认之前的迁移已完成，再使用 MySQL 8 在目标库执行 [24 号字段注释脚本](../../sql/mysql/upgrade-mall-column-comments.sql)。不要重放初始化 SQL 或删除数据卷。该脚本只补空注释，不覆盖已有说明，不回填业务数据；可重复执行。需要临时表与目标表 ALTER 权限，建议避开长事务。如果列定义与受支持的类型或默认值不符，请先用 `SHOW CREATE TABLE` 核查，不要降低校验或强制复制整表。
