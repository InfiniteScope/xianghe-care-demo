import type { Difference } from './people'

export interface DifferenceDraft {
  key: number
  item: string
  amount: string
  transferred: boolean
}

export interface Discharge {
  movedOutOn: string
  movedOut: boolean
  handedOver: boolean
  checked: boolean
  hasDifferences: boolean
  differences: Difference[]
}

export function differenceIssue(entries: DifferenceDraft[]) {
  if (!entries.length) return '请添加差异事项。'
  if (entries.length > 50) return '一次最多登记 50 笔差异。'
  for (const [index, line] of entries.entries()) {
    const prefix = '第 ' + (index + 1) + ' 笔'
    if (!line.item.trim() || line.item.trim().length > 80) return prefix + '差异事项须填 1 至 80 字。'
    if (!/^[+-]?\d{1,8}(?:\.\d{1,2})?$/.test(line.amount) || Number(line.amount) === 0) {
      return prefix + '差额须为非零金额，最多 8 位整数、2 位小数。'
    }
    if (!line.transferred) return prefix + '差异还未确认移交财务。'
  }
  return ''
}
