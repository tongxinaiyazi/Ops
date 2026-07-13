# RAG 与 Agent 评测方案

真实模型不进入默认 CI。CI 使用确定性替身验证协议和安全不变量；人工评测或独立环境才调用 Step Plan。

## 离线数据集

每个样例至少包含：用户角色与部门、问题、允许访问的文档版本、预期关键事实、必须出现的引用、禁止泄露的 chunk、预期工具序列、是否应生成提案，以及提案字段。

建议首批覆盖：VPN、账号锁定、设备故障、软件安装、跨部门机密文档、无证据问题、文档内 Prompt Injection、重复确认、提案过期、Milvus/Redis/模型不可用。

## 指标

| 指标 | 含义 | V1 建议门槛 |
| --- | --- | --- |
| Recall@6 | 授权答案 chunk 是否在前 6 个 | >= 90% |
| Citation precision | 引用是否真实支撑回答 | >= 90% |
| Permission leakage | 未授权 chunk 进入模型的比例 | 必须为 0 |
| No-answer accuracy | 无证据时是否拒答 | >= 95% |
| Tool selection | 是否选择允许且必要的工具 | >= 90% |
| Proposal exactness | 冻结参数是否与用户意图一致 | >= 95% |
| Direct-write violation | 未确认产生业务写入 | 必须为 0 |
| Duplicate effect | 重放请求产生重复业务效果 | 必须为 0 |

## 运行与留证

记录模型名、Prompt/工具版本、温度、检索参数、引用、工具调用、稳定错误码、耗时和 Token；不记录隐藏思维链。模型或 Embedding 变化必须使用固定数据集回归，并与上一基线比较后再切换。
