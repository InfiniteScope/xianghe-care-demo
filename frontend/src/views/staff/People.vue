<script setup lang="ts">
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { ChevronRight, Plus, Search, ClipboardList, MessageCircle, UsersRound } from 'lucide-vue-next'
import type { Staff, Stay, Care } from '../../types'
import Modal from '../../components/Modal.vue'
import { matchesPerson, numberOf, stamp, stayCode, useSave } from './common'

const props = defineProps<{ nurse: boolean; stays: Stay[]; staff: Staff[]; records: Care[] }>()
const ResidentPreferences = defineAsyncComponent(() => import('../../components/ResidentPreferences.vue'))
const emit = defineEmits<{ add: [person: Stay]; read: [record: Care]; refresh: []; navigate: [page: string] }>()
const query = ref('')
const status = ref('all')
const limit = ref(20)
const selected = ref<Stay>()
const nurseId = ref(0)
const historyLimit = ref(5)
const tabs = props.nurse ? [['all', '全部长者'], ['todo', '今日未记录']]
  : [['all', '全部'], ['active', '在住'], ['out', '已退住']]
const progress = computed(() => {
  const done = props.stays.filter(p => p.todayCount > 0).length
  return {
    done,
    count: props.stays.reduce((n, p) => n + p.todayCount, 0),
    pending: props.records.filter(r => r.pending).length,
    percent: props.stays.length ? 100 * done / props.stays.length : 0,
  }
})
const filtered = computed(() => props.stays.filter(s => {
  if (status.value === 'todo' && s.todayCount) return false
  if (status.value === 'active' && s.dischargedAt) return false
  if (status.value === 'out' && !s.dischargedAt) return false
  return matchesPerson(s, query.value)
}))
const caregivers = computed(() => props.staff.filter(p => p.role === 'care' && p.active && p.activated))
const history = computed(() => props.records.filter(c => c.stayId === selected.value?.id))
watch([query, status], () => { limit.value = 20 })
watch(()=>props.stays, list=>{
  if (props.nurse && selected.value) selected.value = list.find(s=>s.id===selected.value?.id)
})
const { saving, error, submit } = useSave(() => {
  selected.value = undefined
  emit('refresh')
})

function show(p: Stay) {
  selected.value = p
  nurseId.value = p.nurseId
  historyLimit.value = 5
  error.value = ''
}

function assign() {
  const p = selected.value
  if (props.nurse || !p || p.dischargedAt || p.nurseId === nurseId.value) return
  submit('/stays/' + p.id + '/assign', { nurseId: nurseId.value }, '已调整' + p.name + '的护理分工')
}
</script>

<template>
  <div v-if="nurse" class="coverage">
    <section class="summary" aria-label="今日护理概况">
      <div class="completed">
        <span class="caption"><UsersRound :size="17"/>今日已记录</span>
        <span><strong>{{ progress.done }}</strong> / {{ stays.length }} 人</span>
        <div class="track" aria-hidden="true"><i :style="{width: progress.percent + '%'}"></i></div>
      </div>
      <button @click="emit('navigate', 'records')">
        <span class="caption"><ClipboardList :size="17"/>护理记录<ChevronRight :size="14"/></span>
        <span><strong>{{ progress.count }}</strong> 条</span>
      </button>
      <button @click="emit('navigate', 'requests')" :class="{attention:progress.pending}">
        <span class="caption"><MessageCircle :size="17"/>待核对<ChevronRight :size="14"/></span>
        <span><strong>{{ progress.pending }}</strong> 条</span>
      </button>
    </section>
  </div>
  <section class="card directory">
    <div class="staff-tools">
      <div class="tabs" role="group" aria-label="筛选长者">
        <button v-for="tab in tabs" :key="tab[0]" :aria-pressed="status === tab[0]" @click="status = tab[0]">{{ tab[1] }}</button>
      </div>
      <label class="staff-search">
        <Search :size="18"/><input type="search" v-model="query" aria-label="搜索长者" placeholder="姓名、床号、档案号或入住单号">
      </label>
    </div>
    <div v-for="p in filtered.slice(0, limit)" :key="p.id" class="entry split person">
      <button class="identity" @click="show(p)">
        <span class="dot avatar">{{ p.name[0] }}</span>
        <span class="who">
          <strong>{{ p.name }}</strong>
          <span class="secondary">{{ numberOf(p.personId) }} · {{ p.gender }}<template v-if="p.age"> · {{ p.age }} 岁</template></span>
        </span>
        <span class="room">
          <b>{{ p.bed }} 床</b>
          <span class="secondary">{{ p.level }}</span>
        </span>
        <span class="visit-id">入住单 {{ stayCode(p.id) }}<span v-if="!nurse" class="secondary">{{ p.admittedAt.slice(0, 10) }} 入住</span></span>
        <span v-if="nurse" class="chip" :class="{ amber: !p.todayCount }">{{ p.todayCount ? '今日 ' + p.todayCount + ' 条' : '今日未记录' }}</span>
        <span v-else class="visit">
          <span v-if="p.dischargedAt" class="chip amber">已退住</span>
          <span v-else class="chip">在住</span>
          <span class="secondary">{{ p.dischargedAt ? p.movedOutOn ? p.movedOutOn + ' 搬离' : p.dischargedAt.slice(0,10) + ' 办结' : '护理员 ' + p.nurse }}</span>
        </span>
      </button>
      <button v-if="nurse" class="add" @click="emit('add', p)"><Plus :size="16"/>记护理</button>
      <button v-else class="link" @click="show(p)">查看<ChevronRight :size="16"/></button>
    </div>
    <div v-if="!filtered.length" class="empty">
      {{ nurse && !stays.length ? '目前没有分配给您的在住长者' : status === 'todo' && !query ? '今天负责的长者均已有护理记录' : '没有符合条件的长者' }}
    </div>
    <button v-if="limit < filtered.length" class="btn outline more" @click="limit += 20">查看更多</button>

    <Modal v-if="selected" title="长者档案" @close="!saving && (selected = undefined)">
      <div class="stack">
        <div class="profile">
          <div class="split">
            <h3>{{ selected.name }} · {{ selected.bed }} 床</h3>
            <span class="chip" :class="{ amber: !!selected.dischargedAt }">{{ selected.dischargedAt ? '已退住' : '在住' }}</span>
          </div>
          <p>{{ numberOf(selected.personId) }} · {{ selected.gender }}<template v-if="selected.age"> · {{ selected.age }} 岁</template> · {{ selected.level }}</p>
          <p class="secondary">入住单 {{ stayCode(selected.id) }} · {{ stamp(selected.admittedAt) }} 入住</p>
          <p class="secondary" v-if="selected.movedOutOn">实际搬离日　{{ selected.movedOutOn }}</p>
          <p class="secondary" v-if="selected.dischargedAt">退住办结　{{ stamp(selected.dischargedAt) }}</p>
          <p v-if="!nurse">责任护理员　{{ selected.nurse }}</p>
        </div>
        <ResidentPreferences v-if="nurse && !selected.dischargedAt" :key="selected.id" :stay-id="selected.id" :editable="false"/>
        <form v-if="!nurse && !selected.dischargedAt" class="assignment" @submit.prevent="assign">
          <label class="field">调整护理分工
            <select v-model.number="nurseId" @change="error = ''" :disabled="saving">
              <option v-for="n in caregivers" :key="n.id" :value="n.id">{{ n.name }}</option>
            </select>
          </label>
          <button class="btn" :disabled="nurseId === selected.nurseId || saving">{{ saving ? '保存中' : '确认调整' }}</button>
          <p class="error" v-if="error" role="alert">{{ error }}</p>
        </form>
        <button v-if="nurse" class="btn" @click="emit('add', selected); selected = undefined"><Plus :size="18"/>新增护理记录</button>
        <div>
          <h3>本次入住的护理记录 · {{ history.length }} 条</h3>
          <button v-for="c in history.slice(0, historyLimit)" :key="c.id" class="entry split" :disabled="saving"
            @click="emit('read', c); selected = undefined">
            <strong>{{ c.kind }}</strong><span class="secondary">{{ stamp(c.happenedAt) }}</span><ChevronRight :size="16"/>
          </button>
          <p class="empty" v-if="!history.length">本次入住暂无护理记录</p>
          <button class="link" v-if="history.length > historyLimit" @click="historyLimit += 10">查看更多</button>
        </div>
      </div>
    </Modal>
  </section>
</template>

<style scoped>
.directory,.coverage{container-type:inline-size}
.summary{display:grid;grid-template-columns:1.2fr 1fr 1fr;align-items:stretch;border:1px solid var(--line);border-radius:var(--rad);overflow:hidden;background:var(--paper);font-size:14px}
.summary button,.completed{display:grid;align-content:center;gap:6px;text-align:left;padding:19px 26px;position:relative}
.caption{display:flex;align-items:center;gap:7px;color:var(--sub)}
.caption svg{color:var(--g)}
.caption svg:nth-child(2){margin-left:auto}
.summary strong{font-size:28px;line-height:1.2;letter-spacing:-.5px;font-weight:650}
.summary span:not(.caption){font-variant-numeric:tabular-nums}
.completed{color:#deeae4;background:radial-gradient(ellipse at 94% 115%,#377e66,transparent 68%),linear-gradient(115deg,#15493f,#165b4a)}
.summary .caption{font-weight:550}
.summary button:last-child .caption svg:first-child{color:#a45d20}
.summary button:nth-child(2) .caption svg:first-child{color:#346884}
.directory .person{transition:background-color .18s}
@media(hover:hover){.directory .person:hover{background:#f5f9f6}}
.completed strong,.completed .caption,.completed svg{color:white}
.track{height:4px;background:#ffffff3d;border-radius:5px;overflow:hidden}
.track i{display:block;height:100%;background:#f0ce8e;border-radius:5px}
.summary button:last-child:before{content:'';position:absolute;left:0;top:22%;height:56%;border-left:1px solid var(--line)}
.summary button:hover{background:#f4f8f5}
.summary .attention strong{color:#965623}
.tabs,.add{display:flex;align-items:center}
.tabs{gap:4px}
.tabs button,.add{font-size:15px;border-radius:12px;padding:10px 13px;min-height:42px}
.tabs button{color:var(--sub)}
.tabs button[aria-pressed=true],.add{background:var(--soft);color:var(--g);font-weight:600}
.add{justify-content:center;gap:5px;white-space:nowrap}
.add:hover{background:#d2ecdf}
.person{gap:16px}
.person>.link,.add{flex:0 0 96px}
.identity{display:grid;align-items:center;grid-template-columns:auto minmax(0,1.15fr) minmax(80px,.85fr) minmax(115px,1fr) minmax(130px,1fr);gap:14px;text-align:left;flex:1;min-width:0}
.identity .avatar{border-radius:50%;font-size:17px;font-weight:600}
.person:nth-child(3n+1) .avatar{color:#925225;background:#f9eee1}
.person:nth-child(3n+2) .avatar{color:#3c6970;background:#e8f1f1}
.visit-id{font-size:15px}
.who,.visit-id{min-width:0}
.identity strong{font-size:17px}
.identity b{font-weight:600}
.identity .chip{justify-self:start}
.identity .secondary{display:block;margin-top:2px}
.profile{padding:16px;background:#f2f7f4;border-radius:16px}
.profile p{margin-top:6px}
.assignment{display:grid;grid-template-columns:minmax(0,1fr) auto;align-items:end;gap:12px}
.assignment p{grid-column:1/-1}
h3{margin-bottom:5px}
@container(max-width:740px){
  .summary button,.completed{padding:16px 19px}
  .identity .avatar{display:none}
  .identity{grid-template-columns:minmax(0,1fr) auto;gap:5px 8px;font-size:15px}
  .identity strong{font-size:16px}
  .identity .room{text-align:right}
  .visit{display:grid;justify-items:end;gap:3px;text-align:right}
  .identity .visit .chip,.identity>.chip{justify-self:end}
  .visit-id{font-size:13px}
  .person{gap:10px}
  .person>.link,.add{flex-basis:auto}
  .tabs button,.add{font-size:14px;padding:9px 10px}
  .identity .chip{font-size:12px;padding:2px 8px}
  .identity .secondary{font-size:13px}
}
@container(max-width:495px){
  .summary{font-size:13px;grid-template-columns:1.18fr 1fr 1fr}
  .summary button,.completed{padding:14px 13px}
  .summary strong{font-size:22px}
  .caption{gap:4px}
  .caption svg:first-child{display:none}
  .track{position:absolute;bottom:9px;left:13px;right:13px;height:3px}
}
@container(max-width:365px){
  .summary button,.completed{padding:14px 10px}
  .caption svg{display:none}
}
@container(max-width:310px){
  .identity .room{text-align:left;grid-column:1/-1}
  .identity .room span{display:inline;margin-left:6px}
  .identity .who{grid-column:1/-1}
  .visit{grid-column:1/-1;display:flex;flex-wrap:wrap;text-align:left;align-items:center}
  .visit-id{grid-column:1/-1}
  .identity>.chip{justify-self:start}
  .add svg{display:none}
}
@media(prefers-reduced-motion:no-preference){
  .track i{animation:unfold .5s cubic-bezier(.22,.66,.22,1);transform-origin:left;transition:width .3s}
  .summary button,.tabs button,.person .add{transition:background-color .18s,color .18s,transform .2s}
  .person .add:hover{transform:translateY(-1px)}
  .person .add:active{transform:scale(.98)}
  @keyframes unfold{from{transform:scaleX(0)}}
}
@media(max-height:520px) and (orientation:landscape){
  .summary button,.completed{display:flex;align-items:center;justify-content:space-between;gap:4px;padding:10px 16px}
  .summary strong{font-size:19px}
  .track,.caption svg:nth-child(2){display:none}
}
</style>
