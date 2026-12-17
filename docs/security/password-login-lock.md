# 密码登录失败分级锁定

仅作用于管理端 `POST /admin-api/system/auth/login` 和会员 `POST /app-api/member/auth/login`。App、网页及小程序复用同一会员账号的失败记录。登录请求结构、业务错误码、验证码和密码加密协议不变。

## 判定规则

- 在一次性验证码通过后检查独立的来源限频，再按数据库用户 ID（大小写等价账号归一）、用户类型和租户检查锁。未注册账号用独立的影子计数和等成本密码比对，不能锁住以后新注册的账号。关闭租户功能时使用独立的 single 命名空间。
- 15 分钟滚动窗口内第 5 次密码错误触发 30 分钟锁。解锁后在最近一次触发锁定的 24 小时内，再累计 3 次窗口内错误，分别升级为 60、120 分钟（封顶）。Redis 服务端时钟为准。已锁定请求不校验密码、不累加账号失败次数、不延长锁，也不返回是否存在该用户或剩余时间。
- 密码与账号状态验证通过即原子清除失败历史；若校验期间并发请求已锁定账号，清除操作会被拒绝，不能签发令牌。距最后一次实际锁定满 24 小时也会清除所有历史（包括未满阈值的失败）。网络错误、验证码/JWE 失败和账号禁用均不作为密码错误。
- 不注销现有会话，不影响短信、社交、扫码登录及找回密码。找回密码不会自动解除仍在生效的密码锁。
- 未知账号、密码错误和锁定统一使用各端原有的凭据错误码。Redis 状态不可用则拒绝密码登录，不切换到本地计数；需监控 Redis 容量和可用性，并避免逐出风控键。

## 配置和验收

默认值由 `PasswordLoginLockProperties` 提供，开箱启用。部署时可在外置配置文件的 `yudao.password-login-lock` 下覆盖默认值（`window`、`first-threshold`、`repeat-threshold`、`first-lock`、`second-lock`、`max-lock`、`reset-after`、`ip-per-minute`、`trusted-proxies`）。所有副本应使用同一配置及 Redis；无需数据库迁移。变更后重启服务。已有锁的到期时间不会被新配置追溯修改。

默认来源限频为每个直连 IP 每分钟 120 个通过验证码的密码登录请求，和账号锁独立。默认不信任转发头；如经 Nginx 反代，必须将直连应用的可信反代**具体 IP**配置到 `trusted-proxies`（示例：`["192.0.2.10"]`，不支持网段），并限制后端端口仅供该代理使用。代理需覆盖而非透传 `X-Real-IP`，例如 `proxy_set_header X-Real-IP $remote_addr;`。未配置会使同一代理下所有用户共享 IP 额度；已配置但代理未提供合法地址时会拒绝访问。已有 JWE 挑战接口的独立限频不由本配置修改。

使用仅监听本机、空库且无持久化的专用临时 Redis 执行集成测试。设置 `VERIFY_REDIS_PORT` 后运行：

```bash
VERIFY_REDIS_PORT=16739 mvn -pl yudao-module-member -am -Dtest=PasswordLoginLockRedisTest,PasswordLoginGuardTest,AdminAuthServiceImplTest,MemberAuthServiceImplStatusTest -Dsurefire.failIfNoSpecifiedTests=false test
```

集成测试直接执行两个 Controller、Service 和真实 Redis 脚本，验证码、用户数据源和令牌签发使用模拟对象；不连接实际业务数据库，不进行真实短信或第三方登录。
