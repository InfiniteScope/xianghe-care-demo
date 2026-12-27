// 接口时间按北京时间给出。日期选择与分组不依赖浏览器所在时区。
const dayMs = 86_400_000
const weekdays = '日一二三四五六'
export const todayInChina = () => new Date(Date.now() + 8 * 3_600_000).toISOString().slice(0, 10)
export const addDays = (day: string, n: number) => new Date(Date.parse(day) + n * dayMs).toISOString().slice(0, 10)
export const dayLabel = (day: string) => Number(day.slice(5, 7)) + '月' + Number(day.slice(8, 10)) + '日'
export const weekday = (day: string) => weekdays.charAt(new Date(day).getUTCDay())
export const localTime = (stamp: string) => stamp.slice(11, 16)
export const stayDays = (admitted: string, today: string) => 1 + (Date.parse(today) - Date.parse(admitted.slice(0, 10))) / dayMs
