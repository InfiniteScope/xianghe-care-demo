import { ref } from 'vue'

export const notice = ref('')
let timer = 0
export function toast(text:string){
  clearTimeout(timer)
  notice.value = text
  timer = window.setTimeout(() => { notice.value = '' }, 3400)
}

export class RequestError extends Error {
  constructor(public status:number, message:string){ super(message) }
}

export async function api<T=void>(path:string, body?:unknown):Promise<T>{
  const write = body !== undefined
  if (write && !navigator.onLine) {
    throw new RequestError(0, '网络已断开，本次操作未发送。请联网后核对再试。')
  }
  let response:Response
  try {
    response = await fetch('/api' + path, {
      method: write ? 'POST' : 'GET', credentials:'same-origin', cache:'no-store',
      headers:write ? {'Content-Type':'application/json','X-Xianghe':'1'} : {},
      body:write ? JSON.stringify(body) : undefined,
      signal: AbortSignal.timeout(15000)
    })
  } catch {
    throw new RequestError(0, write ? '连接中断，请刷新核对办理结果后再试' : '暂时无法连接中心，请检查网络后重试')
  }
  if (response.status === 401 && !['/me','/login','/activate'].includes(path)) {
    window.dispatchEvent(new Event('session-expired'))
  }
  const result = await response.json().catch(()=>null)
  if (!response.ok || result?.code !== 0) {
    throw new RequestError(response.status,result?.message || '服务暂时不可用，请稍后重试')
  }
  return result.data as T
}
