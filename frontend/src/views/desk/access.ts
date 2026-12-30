import type { LinkedAccount, Scope } from '../../types'

export type AccessAction =
  | { kind: 'elder' | 'family' }
  | { kind: 'resend' | 'scope' | 'unlink'; account: LinkedAccount }

export const scopeNames: Record<Scope | 'NONE', string> = {
  NONE: '未共享', PROFILE: '基本档案', CARE: '档案和护理摘要'
}

export function statusOf(account: LinkedAccount) {
  if (!account.active) return '已停用'
  if (account.resetPending) return '由管理员重置中'
  if (account.firstInviteIssued === false) return '待发码'
  if (account.firstInviteExpired) return '首邀失效'
  return account.activated ? '已激活' : '待激活'
}

export function accountHint(account: LinkedAccount) {
  if (!account.active) return '需恢复使用时，请联系院方管理员核验后启用原账号。'
  if (account.resetPending) return '请本人使用管理员交付的新码，在登录页选择“忘记密码”。补发需联系管理员。'
  if (account.firstInviteIssued === false) return '尚未发码，暂不能登录。核验本人身份和意愿后可发放激活码。'
  if (account.firstInviteExpired) return '原邀请已失效，请核验本人身份后重发激活码。'
  if (!account.activated) return '请本人在登录页选择“首次注册”。完成后点“刷新账号”核对。'
  return ''
}

export function usernameIssue(value: string) {
  if (!/^[a-z][a-z0-9._-]{3,31}$/i.test(value)) return '用户名需为 4 至 32 位，以英文字母开头，其余可用字母、数字、点、下划线或短横线。'
  return value.toLowerCase() === 'tester' ? 'tester 是系统保留用户名，请更换。' : ''
}
