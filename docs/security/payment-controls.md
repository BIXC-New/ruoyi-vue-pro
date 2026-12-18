# 支付开发与发布门禁

- 模拟渠道需要两个条件：只激活小写 `local` 或 `dev`（两者可以组合），**且**设置 `MX_PAY_MOCK_ENABLED=true`。默认关闭；无 profile、`pro`、`prod`、未知 profile 或混合生产 profile 时，即使设置为 true，也不会列出可用模拟渠道，创建/启用或调用会被服务端拒绝。已有模拟记录只留作开发数据；无需删掉开发订单来上线。生产必须显式指定生产 profile，不依赖旧仓库的默认 local。新绑定的商城应用原有 wallet/wx_lite 白名单不扩大。
- `MX_PAY_BUSINESS_NOTIFY_ALLOWLIST` 是**平台部署配置**，与支付平台回调本系统的 URL 不同。格式为逗号分隔的 `租户编号/支付应用appKey/order|refund|transfer=完整HTTPS接收地址`（每条选择一个事件，无通配符）。例如：`7/mall/order=https://merchant.example.invalid/events/order,7/mall/refund=https://merchant.example.invalid/events/refund`。请替换为实际受控域名和业务路径，并在启用渠道前覆盖钱包、商城和仍有历史任务的应用。HTTPS 对应可信证书和主机；不允许重定向、用户名密码、查询串、片段或任意动态路径。外网还应使用出口代理和网络策略限制目的地。
- 为保持开发数据可用，单独 local/dev 模式可使用仓库初始数据中的八条 **127.0.0.1:48080、指定事件和业务路径**，不允许其他径路。生产及混合 profile 没有该例外。单租户模式的规则使用租户 0。新建/修改应用通知配置及发送存量通知均会核验；不批准的旧任务不会发出。不要把未导入的业务目的地当成支付渠道故障重试。
- 管理端渠道详情只返回元数据与布尔配置状态，不返回证书、API 密钥或签名材料。留空保留原值；`pay:channel:update` 只可改费率、启停、备注，凭据或商户/网关参数调整还需 `pay:channel:rotate-credential`。执行 `sql/mysql/upgrade-pay-channel-credential-permission.sql` 后手动向确有需要的角色授权，脚本无自动角色授权。新建渠道仍需 `pay:channel:create`。历史环境若实际授出过查询权，按审计记录评估是否轮换真实密钥。管理端、后端一起更新。
- 会员手动同步转账只读取本租户、本会员的等待或处理中记录；15 秒内同笔刷新只发起一次人工查询，自动对账继续独立执行。转账通知日志/状态快照不保留原始请求头和回调正文，验签与支付报表不依赖日志正文。
