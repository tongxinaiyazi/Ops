export type ServiceScenarioKey =
  | 'account-help'
  | 'device-issue'
  | 'network-issue'
  | 'software-request'
  | 'email-collaboration'
  | 'security-incident'
  | 'employee-lifecycle'
  | 'business-system'
  | 'access-request'
  | 'developer-platform'
  | 'data-service'
  | 'other-support'

export interface ServiceScenario {
  key: ServiceScenarioKey
  categoryCode: string
  title: string
  summary: string
  requestTitle: string
  requestDescription: string
  guidance: string
}

export const serviceScenarios: readonly ServiceScenario[] = [
  {
    key: 'account-help',
    categoryCode: 'ACCOUNT',
    title: '账号与身份认证',
    summary: '账号锁定、密码重置、MFA 或基础登录异常。',
    requestTitle: '企业账号或身份认证异常',
    requestDescription: '登录入口或账号：\n问题发生时间：\n脱敏错误提示：\n已经尝试的操作：',
    guidance: '请勿在描述中填写密码、验证码或访问令牌。',
  },
  {
    key: 'device-issue',
    categoryCode: 'DEVICE',
    title: '办公设备故障',
    summary: '电脑、显示器、外设以及办公终端异常。',
    requestTitle: '办公设备需要技术支持',
    requestDescription: '设备类型与资产编号：\n故障现象：\n已经尝试的操作：\n对工作的影响：',
    guidance: '如有资产编号，请只填写公司内部公开编号。',
  },
  {
    key: 'network-issue',
    categoryCode: 'NETWORK',
    title: '网络与 VPN',
    summary: '办公网络、远程接入、VPN 和无线连接问题。',
    requestTitle: '网络或 VPN 连接异常',
    requestDescription: '所在位置或网络环境：\n问题发生时间：\n错误提示：\n影响范围：',
    guidance: '可先询问 Agent，并引用企业网络排障知识。',
  },
  {
    key: 'software-request',
    categoryCode: 'SOFTWARE',
    title: '软件与应用服务',
    summary: '软件安装、许可证、升级以及企业应用异常。',
    requestTitle: '申请软件服务支持',
    requestDescription: '软件或应用名称：\n申请事项或故障现象：\n业务用途：\n期望完成时间：',
    guidance: '涉及许可证时请说明用途，不要粘贴许可证密钥。',
  },
  {
    key: 'email-collaboration',
    categoryCode: 'EMAIL',
    title: '邮件与协作',
    summary: '企业邮箱、日历、会议和即时通信协作异常。',
    requestTitle: '邮件或协作工具需要支持',
    requestDescription: '应用名称：\n异常现象：\n影响的会议或协作范围：\n问题开始时间：',
    guidance: '请勿转发包含敏感正文或外部联系人隐私的完整邮件。',
  },
  {
    key: 'security-incident',
    categoryCode: 'SECURITY',
    title: '信息安全事件',
    summary: '钓鱼邮件、恶意软件、异常登录和设备遗失上报。',
    requestTitle: '上报疑似信息安全事件',
    requestDescription: '事件类型：\n发现时间：\n受影响账号或设备：\n已采取的隔离措施：',
    guidance: '紧急事件请立即上报；仅提供脱敏截图，不上传凭据或 Token。',
  },
  {
    key: 'employee-lifecycle',
    categoryCode: 'ONBOARDING',
    title: '员工入转调离',
    summary: '员工入职准备、岗位调动和离职资源回收。',
    requestTitle: '办理员工 IT 入转调离服务',
    requestDescription: '员工姓名：\n部门与岗位：\n生效日期：\n需要开通或回收的账号、设备和软件：',
    guidance: '额外权限必须说明业务理由，并由直属负责人审批。',
  },
  {
    key: 'business-system',
    categoryCode: 'BUSINESS_SYSTEM',
    title: '业务系统支持',
    summary: 'ERP、费控、人力资源等核心业务系统故障。',
    requestTitle: '核心业务系统出现异常',
    requestDescription: '系统与功能模块：\n业务单据或流程节点：\n错误现象：\n影响人数与截止时间：',
    guidance: '业务单据只填写脱敏编号，不粘贴客户、工资或财务明细。',
  },
  {
    key: 'access-request',
    categoryCode: 'ACCESS_REQUEST',
    title: '业务权限申请',
    summary: '共享目录、业务系统、开发平台和特权权限申请。',
    requestTitle: '申请业务系统或资源访问权限',
    requestDescription: '目标系统或资源：\n所需权限范围：\n业务原因：\n使用期限与审批人：',
    guidance: '遵循最小权限原则；临时权限请填写明确的失效日期。',
  },
  {
    key: 'developer-platform',
    categoryCode: 'DEVELOPER_PLATFORM',
    title: '研发平台',
    summary: '代码仓库、CI/CD、制品库和开发环境问题。',
    requestTitle: '研发平台或流水线需要支持',
    requestDescription: '项目与环境：\n流水线或制品编号：\n失败阶段和脱敏错误码：\n对发布计划的影响：',
    guidance: '不得粘贴仓库访问令牌、部署密钥或包含凭据的配置文件。',
  },
  {
    key: 'data-service',
    categoryCode: 'DATA_SERVICE',
    title: '数据服务',
    summary: '数据报表、分析平台、数据库访问和数据质量问题。',
    requestTitle: '数据平台或报表服务需要支持',
    requestDescription: '数据产品或报表名称：\n查询时间范围：\n异常现象或质量规则：\n业务影响：',
    guidance: '只填写数据集和字段名称，不附真实客户、员工或交易明细。',
  },
  {
    key: 'other-support',
    categoryCode: 'OTHER',
    title: '其他 IT 支持',
    summary: '不属于以上分类的企业 IT 服务请求。',
    requestTitle: '其他 IT 服务请求',
    requestDescription: '需要协助的事项：\n当前现象：\n期望结果：\n对工作的影响：',
    guidance: '请提供可复现的信息，避免写入敏感数据。',
  },
]

export function findServiceScenario(value: string | null | undefined): ServiceScenario | undefined {
  if (!value) return undefined
  return serviceScenarios.find((scenario) => scenario.key === value)
}
