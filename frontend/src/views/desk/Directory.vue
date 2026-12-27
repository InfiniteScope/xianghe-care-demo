<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChevronRight, LogIn, LogOut, Search } from 'lucide-vue-next'
import type { Stay } from '../../types'
import { codeOf, displayTime, stayCode } from './people'

const props = defineProps<{ events: boolean; people: Stay[]; visits: Stay[] }>()
defineEmits<{ select: [visit: Stay] }>()
const query = ref('')
const filter = ref('')
const date = ref('')
const limit = ref(15)
const choices = computed(() => props.events ? ['入住', '退住'] : ['在住', '已退住'])
const matches = (stay: Stay, actor = '') => {
  const value = query.value.trim().toLowerCase()
  if (/^p?\d+$/.test(value)) return stay.personId === Number(value.replace(/^p/, ''))
  if (/^s\d+$/.test(value)) return stay.id === Number(value.slice(1))
  return !value || [stay.name, codeOf(stay.personId), stay.documentNo ?? '', stay.bed, actor]
    .some(str => str.toLowerCase().includes(value))
}
const residents = computed(() => props.people.filter(stay =>
  matches(stay) && (!filter.value || filter.value === (stay.dischargedAt ? '已退住' : '在住'))))
const actions = computed(() => props.visits.flatMap(stay => {
  const events = [{ stay, label: '入住', when: stay.admittedAt, actor: stay.admittedBy }]
  if (stay.dischargedAt) events.push({
    stay, label: '退住', when: stay.dischargedAt, actor: stay.dischargedBy ?? ''
  })
  return events
}).filter(event => matches(event.stay, event.actor)
  && (!filter.value || filter.value === event.label)
  && (!date.value || event.when.startsWith(date.value)))
  .sort((a, b) => b.when.localeCompare(a.when) || b.stay.id - a.stay.id || b.label.localeCompare(a.label)))
const count = computed(() => props.events ? actions.value.length : residents.value.length)
watch([query, filter, date], () => { limit.value = 15 })
function reset() {
  query.value = ''
  filter.value = ''
  date.value = ''
}
</script>

<template>
  <section class="card directory">
    <div class="toolbar">
      <div class="row filters" role="group" aria-label="按状态筛选">
        <button :aria-pressed="!filter" @click="filter = ''">全部</button>
        <button v-for="item in choices" :key="item" :aria-pressed="filter === item" @click="filter = item">{{ item }}</button>
      </div>
      <input v-if="events" v-model="date" type="date" aria-label="按办理日期筛选" class="date">
      <label class="lookup">
        <Search :size="18" />
        <input v-model="query" type="search" :aria-label="events ? '搜索入退住记录' : '搜索长者'"
          :placeholder="events ? '姓名、单号、床号或经办人' : '姓名、模拟证件号或长者编号'">
      </label>
    </div>
    <div v-if="!count" class="empty">
      {{ events ? '没有找到相应的入退住记录' : '没有匹配的长者' }}
      <button v-if="query || filter || date" class="link" @click="reset">清除筛选</button>
    </div>
    <template v-else-if="events">
      <button v-for="event in actions.slice(0, limit)" :key="event.stay.id + event.label" class="item event"
        @click="$emit('select', event.stay)">
        <span :class="['tag', { ended: event.label === '退住' }]">
          <LogIn v-if="event.label === '入住'" :size="15" /><LogOut v-else :size="15" />{{ event.label }}
        </span>
        <span class="identity"><strong>{{ event.stay.name }}</strong><small>{{ stayCode(event.stay.id) }} · {{ codeOf(event.stay.personId) }}</small></span>
        <span class="bed">{{ event.stay.bed }} 床</span>
        <span class="actor">经办 {{ event.actor || '未登记' }}</span>
        <time>{{ displayTime(event.when) }}
          <small v-if="event.label === '退住' && event.stay.movedOutOn && !event.when.startsWith(event.stay.movedOutOn)">
            {{ event.stay.movedOutOn }} 搬离
          </small>
        </time>
        <ChevronRight :size="18" />
      </button>
    </template>
    <template v-else>
      <button v-for="person in residents.slice(0, limit)" :key="person.personId" class="item resident"
        @click="$emit('select', person)">
        <span class="avatar">{{ person.name[0] }}</span>
        <span class="identity">
          <strong>{{ person.name }}</strong>
          <small>{{ codeOf(person.personId) }} · {{ person.documentNo }}</small>
        </span>
        <span class="bed">{{ person.bed }} 床<small>{{ person.age }} 岁 · {{ person.level }}</small></span>
        <time>{{ person.dischargedAt ? '退住' : '入住' }}于 {{ (person.movedOutOn || person.dischargedAt || person.admittedAt).slice(0, 10) }}
          <small>入住单 {{ stayCode(person.id) }}</small>
        </time>
        <span :class="['tag', { ended: !!person.dischargedAt }]">{{ person.dischargedAt ? '已退住' : '在住' }}</span>
        <ChevronRight :size="18" />
      </button>
    </template>
    <button v-if="count > limit" class="btn outline more" @click="limit += 15">
      查看更多 · 剩余 {{ count - limit }} {{ events ? '条' : '人' }}
    </button>
  </section>
</template>

<style scoped>
.directory { min-width: 0; }
.toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 16px; flex-wrap: wrap; }
.filters { gap: 3px; margin-right: auto; }
.filters button { padding: 9px 14px; color: var(--sub); border-radius: 11px; font-weight: 600; }
.filters button[aria-pressed=true], .filters button:hover { background: var(--soft); color: var(--g); }
.toolbar .date[type=date] { width: auto; max-width: 100%; }
.lookup { position: relative; min-width: 0; width: min(100%, 300px); }
.lookup svg { position: absolute; color: var(--sub); top: 50%; transform: translateY(-50%); left: 12px; }
.lookup input { padding-left: 38px; }
.item { width: 100%; display: grid; gap: 14px; align-items: center; padding: 15px 5px; text-align: left; border-top: 1px solid var(--line); overflow-wrap: anywhere; }
.resident { grid-template-columns: 46px minmax(130px, 1.6fr) minmax(88px, 1fr) minmax(150px, 1fr) 75px 20px; }
.event { grid-template-columns: 74px minmax(92px, 1.5fr) minmax(88px, 1fr) minmax(90px, 1fr) 156px 20px; }
.item:hover { background: #f7fbf8; }
.item, .filters button { transition: color .16s, background .16s; }
.item:hover strong { color: var(--g); }
.item .identity { min-width: 0; }
.item .identity strong { font-size: 17px; }
.item .tag { gap: 5px; white-space: nowrap; }
.item .tag svg { color: inherit; }
.item time small { font-size: 13px; }
.item > svg { transition: transform .18s ease; }
.item:hover > svg { transform: translateX(3px); }
.item small, .item time, .actor, .item svg { display: block; color: var(--sub); font-size: 14px; }
.item small { margin-top: 2px; }
.item .tag { justify-self: start; }
.item .ended { background: #f5eedf; color: #8a601d; }
.avatar { background: var(--soft); color: var(--strong); border-radius: 50%; display: grid; place-items: center; width: 44px; height: 44px; font-weight: 700; }
.more { width: 100%; margin-top: 8px; }
@media (max-width: 980px) {
  .toolbar .lookup { flex-grow: 1; }
  .event, .resident { grid-template-columns: minmax(0, 1.4fr) minmax(70px, 1fr) auto 18px; gap: 6px; }
  .event { grid-template-columns: auto 1fr 1fr 18px; }
  .identity, .bed, .resident .tag, .event .tag { grid-row: 1; }
  .event .actor { grid-row: 2; grid-column: 3; }
  .item time { grid-row: 2; grid-column: 1 / 3; }
  .item time small { display: inline; padding-left: 6px; }
  .event .identity { grid-column: 2; }
  .event .tag { padding: 5px 7px; }
  .resident .bed { min-width: 0; }
  .resident .avatar { display: none; }
  .item > svg { grid-row: 1 / 3; grid-column: 4; }
}
@media (max-width: 640px) {
  .directory { padding: 12px; }
  .filters { width: 100%; }
  .filters button { flex: 1; }
  .date { flex-grow: 1; }
  .item { font-size: 15px; padding-inline: 0; gap: 6px; }
  .item small, .item time, .actor { font-size: 13px; }
}
@media (max-width: 380px) {
  .resident { grid-template-columns: 1fr 80px 16px; }
  .resident .tag { grid-row: 2; grid-column: 2; }
  .resident time { grid-column: 1; }
  .resident > svg { grid-column: 3; }
  .item time small { display: block; padding-left: 0; }
  .event .tag svg { display: none; }
}
</style>
