import type { Grant, Home, Me, ResidentOption } from '../../types'

// 换页会重新挂载 Client。登录对象仅在本次会话中复用，退出后不再持有它或对应的选择。
export const selectedStays = new WeakMap<Me, number>()

// 同名时补充服务端已返回的编号，便于切换、撤权与二次确认时辨认。
export function residentLabel(person: ResidentOption, options: ResidentOption[]) {
  const sameName = options.some(other => other.name === person.name && other.stayId !== person.stayId)
  return sameName ? person.name + '（入住单 S' + person.stayId + '）' : person.name
}

export function grantLabel(person: Grant, grants: Grant[]) {
  const sameName = grants.some(other => other.name === person.name && other.accountId !== person.accountId)
  return sameName ? person.name + '（账号编号 ' + person.accountId + '）' : person.name
}

// 后端负责校验与裁剪。当前选择失效时不能把另一位长者的资料当作本次结果。
export function familyHome(result: Home, requested?: number): Home {
  const { stay, residents } = result
  const option = residents.find(item => item.stayId === stay?.id)
  if (!stay || !option || (requested !== undefined && requested !== stay.id)) {
    return { stay: null, residents, grants: [], records: [] }
  }
  const care = result.scope === 'CARE' && option.scope === 'CARE'
  return { stay, residents, grants: [], scope: care ? 'CARE' : 'PROFILE', records: care ? result.records : [] }
}
