import { ref } from 'vue'
import { api, toast } from '../../api'
import type { Stay, Care } from '../../types'

export function numberOf(id: number) {
  return 'P' + String(id).padStart(4, '0')
}

export function stayCode(id: number) {
  return 'S' + String(id).padStart(4, '0')
}

export function matchesPerson(p: Stay | Care, query: string) {
  const q = query.trim()
  const visit = q.match(/^(?:#|入住单号?\s*S?|S)\s*(\d+)$/i)
  if (visit) return ('stayId' in p ? p.stayId : p.id) === Number(visit[1])
  if (/^p?\d+$/i.test(q)) return p.personId === Number(q.replace(/^p/i, ''))
  return p.name.includes(q) || p.bed.includes(q)
}

export function stamp(iso: string) {
  return iso.slice(0, 16).replace('T', ' ')
}

// 接口统一使用不带偏移量的北京时间，避免随浏览器时区变化。
export function chinaTime() {
  return new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 19)
}

export function messageOf(error: unknown) {
  return error instanceof Error ? error.message : '连接失败，请稍后重试'
}

export function useSave(done: () => void, onError?: (e: unknown) => void) {
  const saving = ref(false)
  const error = ref('')
  async function submit(path: string, payload: Record<string, unknown>, message: string) {
    if (saving.value) return
    saving.value = true
    error.value = ''
    try {
      await api(path, payload)
      toast(message)
      done()
    } catch (e) {
      error.value = messageOf(e)
      onError?.(e)
    } finally {
      saving.value = false
    }
  }
  return { saving, error, submit }
}
