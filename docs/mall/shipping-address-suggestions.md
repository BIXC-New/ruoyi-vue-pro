# 暮雪商城：收货地址搜索与地图选点

## 使用方法

收货地址可一直手填。微信小程序额外提供「地图选址」：顾客主动点击后才调起原生地图。返回的地点只写入当前表单，不保存经纬度、不修改收货人或电话、不自动提交；系统能唯一匹配行政区时填入省市区，否则由顾客手选。正式小程序需要在微信后台声明实际用途并完成相应隐私配置，再用目标 AppID 真机验证。

可选的「搜索小区或楼宇」由后端开关控制。先选省市区，再主动打开搜索，输入小区或楼宇名称并选择结果。不要在搜索框写姓名、手机号、门牌或房号；门牌及房号只需填在正式地址字段。选中结果只更新详细地址，不更改已选省市区，也不提交地址。服务关闭、不可用或没有结果时仍可手填。这个功能和微信小程序的原生地图是两条独立路径。

## 后端配置

配置位于 `yudao-server/src/main/resources/application-address-suggestions.yaml`，由基础 `application.yaml` 导入。属 `yudao.member.address-suggestions` 命名空间。默认关闭，不会自动调用腾讯。

| 配置 | 用途 |
| --- | --- |
| `enabled` | 总开关，默认 false，部署变量 `MX_TENCENT_MAP_ENABLED` |
| `endpoint` | 腾讯地点输入提示接口，部署变量 `MX_TENCENT_MAP_ENDPOINT`，官方路径 `/ws/place/v1/suggestion` |
| `allowed-hosts` | 服务端允许的出站主机 |
| `timeout-ms` | 出站超时，默认 1500 ms |
| `member-per-minute` | 单会员每分钟上限，默认 12 |
| `tenant-per-minute` | 单租户每分钟上限，默认 180 |
| `tenant-keys` | 当前租户专用服务端密钥，示例租户 1 通过 `MX_TENCENT_MAP_KEY_TENANT_1` 注入 |

腾讯侧需要给项目配置相应 WebService 权限、配额和凭据。密钥只放受控的服务端环境，不填前端、装修配置，不把服务商完整请求地址、密钥或查询原文写进日志。关联诊断优先使用租户编号、请求 ID、耗时和结果码。

## 调用与验收

- 登录会员先调用 `GET /app-api/member/address/suggestions-enabled`，仅显式为 true 时前端才提供搜索。此接口不探测腾讯。
- `POST /app-api/member/address/suggestions` 使用 JSON `{areaId, keyword}`，仅发送已选区县编号和专用搜索词。后端校验区县，调用配置的服务商，不发送收件人、电话、经纬度或完整地址表单。结果只返回候选 `{name, address}`，前端最多展示五条。
- 在隔离环境分别验证：关闭或无密钥不调用腾讯、开关在租户 A 开启不替租户 B 复用密钥、选区县后搜索和切换地区不展示旧结果、定位或联想失败仍可手填、未点「保存」不创建地址。模拟验证不代表目标 AppID 已过隐私审批或腾讯生产服务已可用。
