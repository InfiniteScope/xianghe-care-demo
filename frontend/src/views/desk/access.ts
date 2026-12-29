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
  return account.activated ? '已激活' : '待激活'
}

export function usernameIssue(value: string) {
  if (!/^[a-z][a-z0-9._-]{3,31}$/i.test(value)) return '用户名需为 4 至 32 位，以英文字母开头，其余可用字母、数字、点、下划线或短横线。'
  return value.toLowerCase() === 'tester' ? 'tester 是系统保留用户名，请更换。' : ''
}
