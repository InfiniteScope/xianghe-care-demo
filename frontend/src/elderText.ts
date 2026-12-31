import { ref } from 'vue'
import { toast } from './api'

const key = 'xianghe.extraText'

function readPreference() {
  try {
    return localStorage.getItem(key) === 'true'
  } catch {
    return false
  }
}

// 仅在长者界面应用。禁用本地存储时，切页仍沿用本次打开页面时的选择。
export const extra = ref(readPreference())

export function toggleSize() {
  extra.value = !extra.value
  try {
    localStorage.setItem(key, String(extra.value))
  } catch { /* 当前标签页继续使用内存中的字号 */ }
  toast(extra.value ? '已使用特大字' : '已使用大字')
}
