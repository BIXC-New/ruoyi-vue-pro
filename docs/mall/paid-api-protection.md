# 短信与快递轨迹：应用层费用保护

## 接入和配置

- 在已匹配的控制器方法上使用 `@PaidApi(SMS)` 或 `@PaidApi(TRACKING)`。管理端和会员端发送短信验证码、管理端模板试发、两端查物流共五个入口。预检、供应商回调、支付回调、普通浏览不匹配此拦截器。
- 入口只做粗筛。内部任务和其他业务触发短信仍要通过 `SmsSendServiceImpl`；查轨迹必须先校验订单归属，再经过 `ExpressTrackCache`。新资源在收费调用前通过 `PaidApiGuard.reserve(resource, new Budget(key, max, millis[, cost]), ...)` 同时检查业务键、账号、租户和总额；key 必须由可信业务字段构造，敏感标识先摘要。每组必须有规则且不能重复 key，不为每种新资源自动启用 HTTP 拦截。
- 共享 Redis，所有实例应使用相同配置。资源种类决定 Redis Cluster 哈希槽。一次 Lua 脚本通过后才增加该组计数；各阶段分开预占，不因后续拒绝、超时或失败退款。固定窗口从首次预占开始，不是自然日或滑动窗口。Redis 不可用时拒绝新的付费调用。配额表示尝试次数，不代表实际账单，也不能替代供应商硬限额、费用告警及边缘防护。
- `application.yaml` → `yudao.paid-api`。默认短信：已登录发送入口 10 次/小时，单收件人所有模板 30 次/24 小时，单租户 500 次/24 小时，全平台 2000 次/24 小时。快递实际刷新：每个租户内账号 30 次/小时，同承运人和运单号 4 次/小时，单租户 2000 次/24 小时，全平台 10000 次/24 小时。各渠道共享总额。未绑定租户的内部短信使用独立公共租户桶，仍计入总额。
- 验证码沿用 `yudao.sms-code`：手机号跨场景共用 1 分钟冷却和 10 次/24 小时，原数据库自然日和同场景限制仍有效。四位随机码 1000–9999，配置禁止固定验证码。原有每条验证码 5 次校验失败上限和 SQL 条件更新一次消费仍在。验证码绑定签发租户：查询与一次核销均校验租户，租户缺失或被忽略时拒绝；多租户模式下历史租户 0 的验证码不可用。共用的收费额度不受此隔离影响。
- IP 只作辅助：`auxiliary-ip-enabled: true` 时短信入口共 6 次/分钟、查物流入口共 60 次/分钟，验证码另按来源 IP 自然小时 10 次、自然日 20 次。关闭此开关不影响业务配额和密码锁定。共享出口较多时按实测调整。
- 与密码锁定共用 `yudao.password-login-lock.trusted-proxies`，默认空，仅用服务端直连地址。反代须覆盖 X-Real-IP（如 Nginx 使用 `proxy_set_header X-Real-IP $remote_addr;`），仅将可信直连反代地址加入白名单，阻止用户绕过反代直连；不要启用无信任边界的转发头重写。信任的反代未传单一有效 IP 时拒绝。不配置反代可能导致共享额度误伤。

## 失败与核对

1. 短信在日志和异步事件前校验额度；禁用模板或渠道不扣发送预算。提交事务后才异步投递；无事务沿用异步事件。用日志 ID、INIT 且发送时间为空进行 SQL 原子认领，同一日志不重复调用。Spring 本地事件不是持久队列；进程中断可能丢失事件，认领后中断可能停在 INIT。发送异常标记 RESULT_UNKNOWN，先按日志号核对供应商，禁止直接重发。不同日志 ID 和供应商 SDK 内部重试不属于此防重复保证。
2. 物流命中缓存不扣外部刷新预算；未命中必须先取得同单 1 分钟刷新许可，复查缓存后才预占。额度不足、故障或超时时优先用允许期内旧轨迹，否则返回暂不可用。入口短时 IP 规则独立于外部预算。
3. 验证时只用空的、可丢弃的回环 Redis，设置 VERIFY_REDIS_PORT 运行 PaidApiGuardRedisTest（DB 8）。另运行 SmsCodeServiceImplTest、SmsLogServiceImplTest、SmsSendServiceImplTest、ExpressTrackCacheTest；只使用模拟供应商。

## 租户在线限额（系统管理 → 收费接口额度）

- 新建 MySQL 数据卷由 Compose 第 20 步初始化；存量库先执行 `sql/mysql/upgrade-paid-quota.sql`，再更新后端和管理端。核实菜单、两个权限及两张表，按需将菜单、查看和修改权限分别分配给租户套餐和角色。默认不向普通角色授权。多实例必须先部署一致的上限和守卫版本，再开放菜单；旧版本节点不识别在线限额。
- GET `/admin-api/system/paid-quota/list`（`system:paid-quota:query`）查看本租户生效额度和硬上限，不代表余额；PUT `/admin-api/system/paid-quota/update`（`system:paid-quota:update`）只接受一个对象，例如 `{"key":"sms","limit":80,"version":0}`。版本来自列表，冲突需重读再修改。拒绝额外字段、非法键、非整数、零、负值或越界。当前租户来自认证与服务端上下文，拒绝跨租户代访；无多租户时统一作用域 0。普通业务配置接口不维护此独立表。
- 租户值与 `infra_paid_quota_audit` 的租户、操作者、变更前后生效值、时间和版本同事务写入。保留审计历史；回退时通过同一界面提交上一版额度，不删记录、不重置 Redis。部署上限调低会截断已有较大值，但不改写库中原值；以后提高部署上限前请复核超限历史配置。
- 允许下调的固定统计窗口：短信 sms、物流 tracking、地址联想 address、同城配送询价 delivery、小程序码 qr 为每 24 小时次数；会员上传 upload 为每 24 小时 MiB；管理端预签名 presign 为每分钟次数。仅注册已安装模块。短信、物流上限沿用 yudao.paid-api；地址和同城分别沿用 yudao.member.address-suggestions 与 yudao.trade.local-delivery-budget 的 tenant-per-day；媒体上限见 yudao.paid-media。用户、手机号、IP、全局限制、窗口、信任代理和服务开关均不开放。额度不是供应商实际余量，也不能替代供应商费用上限。
- 每次真实计费尝试在 Redis 预扣前按主键读取主库，不设本地策略缓存；新事务可见已提交修改，已开始的事务、已读规则的请求、已预扣和已进入队列的任务不追溯取消。保持原 Redis 键和 TTL；下调至低于当前用量后，后续请求拒绝直到窗口到期或再次提高额度。无配置记录才使用部署上限；查询失败、缺表、Redis 不可用均不放行新收费操作，物流缓存命中不受额度影响。
- 多租户模式须为通知、任务和短信试发提供有效租户上下文，缺失或忽略租户的调用不发送（包括原来可能共用 tenant:null 的平台通知）；不要根据未知来源自行猜测租户。单租户短信保留原 tenant:null 计数键；单租户物流使用 0。上线前在测试环境逐个验证实际通知任务。守卫并非网络层 DDoS 防护，仍需入口限流。

短信验证码固定使用 SecureRandom 均匀生成 1000–9999，历史配置 `yudao.sms-code.begin-code` / `end-code` 已移除绑定并忽略，不得用于测试固定验证码。收费守卫硬上限默认来自绑定属性，可在部署环境通过 `YUDAO_PAID_API_SMS_TENANT_DAY`、`YUDAO_PAID_API_TRACKING_TENANT_DAY`、`YUDAO_PAID_MEDIA_UPLOAD_MIB`、`YUDAO_PAID_MEDIA_PRESIGN_MINUTE`、`YUDAO_PAID_MEDIA_QR_DAY` 等外部配置调整。
