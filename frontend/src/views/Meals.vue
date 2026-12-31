<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { Check, CookingPot, MoonStar, Plus, RefreshCw, Sun, Sunrise, Type } from 'lucide-vue-next'
import { api, toast, RequestError } from '../api'
import { extra, toggleSize } from '../elderText'
import Modal from '../components/Modal.vue'
import ResidentPreferences from '../components/ResidentPreferences.vue'
import type { Me, MealBoard, MealChoice, MealMenu, MealSlot } from '../types'

const props=defineProps<{me:Me}>()
const role=props.me.role
const admin=role==='admin'
const canOrder=role==='elder'||role==='care'
const slots=[
  {id:'BREAKFAST',label:'早餐',time:'07:00',icon:Sunrise},
  {id:'LUNCH',label:'午餐',time:'11:00',icon:Sun},
  {id:'DINNER',label:'晚餐',time:'17:00',icon:MoonStar}
] as const
const dishes=[{id:'FIRST',key:'first',title:'A 餐'},{id:'SECOND',key:'second',title:'B 餐'}] as const
const board=ref<MealBoard>()
const preferences=ref<InstanceType<typeof ResidentPreferences>>()
const date=ref('')
const stayId=ref<number>()
const loading=ref(false), busy=ref(false)
const error=ref(''), warning=ref('')
const publishing=ref<MealSlot>()
const sampleId=ref<number>()
const first=ref(''), second=ref('')
const confirming=ref<{stayId:number;menu:MealMenu;choice:MealChoice|'CANCEL';previous:MealChoice|'NONE'}>()
const current=computed(()=>board.value?.residents.find(p=>p.stayId===stayId.value))
const week=computed(()=>{
  const b=board.value
  if(!b) return []
  const start=Date.parse(b.today+'T00:00:00Z')
  return Array.from({length:7},(_,i)=>{
    const day=new Date(start+86400000*i)
    const key=day.toISOString().slice(0,10)
    return {key,day:day.getUTCDate(),month:day.getUTCMonth()+1,
      label:i===0?'今天':i===1?'明天':'周'+'日一二三四五六'[day.getUTCDay()],
      count:b.menus.filter(m=>m.date===key).length}
  })
})
const meals=computed(()=>slots.map(slot=>{
  const menu=board.value?.menus.find(m=>m.date===date.value&&m.slot===slot.id)
  const order=board.value?.orders.find(o=>o.menuId===menu?.id && o.stayId===stayId.value)
  return {...slot,menu,selected:order?.choice,closed:menu?.closed??(date.value===board.value?.today && board.value.now.slice(11,16)>=slot.time)}
}))
const total=computed(()=>meals.value.reduce((sum,m)=>sum+(m.menu?.firstCount||0)+(m.menu?.secondCount||0),0))
const title=computed(()=>slots.find(s=>s.id===(publishing.value||confirming.value?.menu.slot))?.label)
const dateLabel=computed(()=>date.value.slice(5).replace('-',' 月 ')+' 日')
async function refresh(){
  if(loading.value||preferences.value?.editing) return
  loading.value=true
  error.value=''
  try {
    const data=await api<MealBoard>('/meals')
    if(preferences.value?.editing) return
    board.value=data
    // 截止仅禁止修改，晚间也能回看今天。刷新时保留仍在七天内的选择。
    if(!week.value.some(day=>day.key===date.value)) date.value=data.today
    if(current.value) void preferences.value?.refresh()
    else if(role==='elder') stayId.value=data.residents[0]?.stayId
    else if(role==='care' && stayId.value!==undefined){
      // 名单变化时不得自动替换代订对象。
      stayId.value=undefined
      toast('原长者已不在负责名单中，请重新选择')
    }
  } catch(e){
    if(preferences.value?.editing) return
    error.value=(e as Error).message
    board.value=undefined
  } finally {loading.value=false}
}
let timer:number
function refreshIfIdle(){
  if(!document.hidden&&!publishing.value&&!confirming.value&&!busy.value) void refresh()
}
onMounted(()=>{
  void refresh()
  timer=window.setInterval(refreshIfIdle,60000)
  document.addEventListener('visibilitychange',refreshIfIdle)
})
onUnmounted(()=>{window.clearInterval(timer);document.removeEventListener('visibilitychange',refreshIfIdle)})
function close(){
  if(busy.value)return
  confirming.value=undefined
  publishing.value=undefined
  sampleId.value=undefined
  first.value=second.value=warning.value=''
}
function replaceExample(menu:MealMenu){
  sampleId.value=menu.id
  publishing.value=menu.slot
  first.value=menu.first
  second.value=menu.second
}
function review(menu:MealMenu,choice:MealChoice|'CANCEL',previous:MealChoice|'NONE'){
  if(!current.value || loading.value || busy.value) return
  confirming.value={stayId:current.value.stayId,menu,choice,previous}
  if(choice!=='CANCEL') void preferences.value?.refresh()
}
async function save(){
  if(busy.value||loading.value)return
  busy.value=true
  warning.value=''
  let stale=false
  try{
    const choice=confirming.value
    if(publishing.value){
      await api('/meals/menu',{date:date.value,slot:publishing.value,sampleId:sampleId.value,first:first.value.trim(),second:second.value.trim()})
      toast('菜单已发布')
    }else if(choice && current.value && choice.stayId===current.value.stayId){
      await api('/meals/order',{menuId:choice.menu.id,sample:choice.menu.sample,stayId:choice.stayId,choice:choice.choice,previous:choice.previous})
      toast(choice.choice==='CANCEL'?'已退餐':choice.previous==='NONE'?'已订餐':'已换餐')
    }else return
    stale=true
  }catch(e){
    if (e instanceof RequestError && [0,403,404,409].includes(e.status)){
      stale=true
      toast(e.message)
    }else warning.value=(e as Error).message
  }finally{
    busy.value=false
    if(stale){close();await refresh()}
  }
}
</script>

<template>
  <div class="meals stack" :class="{large:role==='elder',extra:role==='elder'&&extra}">
    <div class="split heading">
      <h1>{{admin?'膳食管理':'一周菜谱'}}</h1>
      <div class="row">
        <button v-if="role==='elder'" class="link" :aria-pressed="extra" aria-label="切换特大字" @click="toggleSize"><Type :size="18"/>{{extra?'切回大字':'特大字'}}</button>
        <button class="btn outline" :disabled="loading||busy" @click="refresh"><RefreshCw :size="17"/>刷新</button>
      </div>
    </div>
    <p class="error" role="alert" v-if="error">{{error}}</p>
    <p class="empty" v-else-if="!board">正在读取本周菜谱…</p>
    <template v-else>
      <section class="week card">
        <div class="row intro" aria-live="polite">
          <CookingPot :size="32"/>
          <div>
            <h2>{{dateLabel}} · {{admin?'备餐 '+total+' 份':'一日三餐'}}</h2>
            <p>{{admin?'每天三餐，每餐提供两种搭配。':'按北京时间显示，订餐截止后仍可看菜品。'}}</p>
          </div>
        </div>
        <div class="days" role="group" aria-label="选择用餐日期">
          <button v-for="day in week" :key="day.key" :aria-label="day.month+'月'+day.day+'日 '+day.label+(day.count?' 已排 '+day.count+' 餐':' 暂未排餐')"
            :aria-pressed="date===day.key" @click="date=day.key">
            <span>{{day.label}}</span><b>{{day.day}}</b><i :class="{dot:day.count}"/>
          </button>
        </div>
      </section>
      <label class="select-resident field" v-if="role==='care'&&board.residents.length">为负责的长者代订
        <select v-model="stayId">
          <option :value="undefined" disabled>请选择要代订的长者</option>
          <option v-for="person in board.residents" :key="person.stayId" :value="person.stayId">{{person.bed}} 床 · {{person.name}}</option></select>
      </label>
      <p v-if="canOrder&&!current" class="muted">{{role==='care'?(board.residents.length?'代订前请先核对长者姓名和床号。':'目前没有分配给您的在住长者。'):'没有有效入住，仅可查看院内菜单。'}}</p>
      <p v-else-if="!canOrder&&!admin" class="muted">可查看本院发布的菜单，订餐请由长者本人或责任护理员办理。</p>
      <div class="servings">
        <section v-for="meal in meals" :key="meal.id" class="card meal" :data-slot="meal.id">
          <div class="row meal-header">
            <span class="period"><component :is="meal.icon" :size="25"/></span>
            <div><h2>{{meal.label}}</h2><p class="muted">{{meal.time}} {{meal.closed?'已截止':'截止'}}</p></div>
            <span class="tag" v-if="admin&&meal.menu">{{(meal.menu.firstCount||0)+(meal.menu.secondCount||0)}} 份</span>
          </div>
          <template v-if="meal.menu">
            <span class="example" v-if="meal.menu.sample">演示菜谱</span>
            <div class="option" :class="{ordered:meal.selected===dish.id}" v-for="dish in dishes" :key="dish.id">
              <div class="split">
                <b>{{dish.title}}</b>
                <strong v-if="admin">{{(dish.id==='FIRST'?meal.menu.firstCount:meal.menu.secondCount)??0}} 份</strong>
                <strong class="row" v-else-if="meal.selected===dish.id"><Check :size="18"/>已订</strong>
              </div>
              <p>{{meal.menu[dish.key]}}</p>
              <button v-if="canOrder&&current&&!meal.closed&&meal.selected!==dish.id"
                class="btn outline" :aria-label="meal.label+(meal.selected?'换成':'选择')+dish.title" :disabled="loading"
                @click="review(meal.menu,dish.id,meal.selected||'NONE')">
                {{meal.selected?'换成':'选择'}}{{dish.title}}
              </button>
            </div>
            <button v-if="admin&&meal.menu.replaceable"
              class="btn outline replace" :disabled="loading" @click="replaceExample(meal.menu)">替换{{meal.label}}示例</button>
            <button v-if="meal.selected&&!meal.closed" class="link cancel" :disabled="loading"
              @click="review(meal.menu,'CANCEL',meal.selected)">取消{{meal.label}}订餐</button>
          </template>
          <div v-else class="waiting">
            <p>{{meal.closed?'院方未发布本餐菜品':'尚未发布菜单'}}</p>
            <button class="btn" v-if="admin&&!meal.closed" :disabled="loading" @click="publishing=meal.id"><Plus :size="18"/>发布{{meal.label}}</button>
          </div>
        </section>
      </div>
      <ResidentPreferences v-if="canOrder && current" ref="preferences" :key="current.stayId" meal
        :stay-id="current.stayId" :editable="role==='elder'" :extra="role==='elder'&&extra"/>
      <p class="tip muted">{{admin?'订餐按本次入住统计，已退住的长者不计入备餐份数。':'餐次截止前可更换或取消。如有饮食限制或临时外出，请与护理员确认。'}}</p>
    </template>
    <Modal v-if="publishing" :title="'发布'+title" @close="close">
      <form class="stack" @submit.prevent="save">
        <p class="muted" v-if="sampleId">请核对两套菜品。已有订餐记录的示例不能替换。</p>
        <p class="muted">{{dateLabel}} · {{title}}。发布后全院可见，本餐不可重复发布，请先核对。</p>
        <label class="field">A 餐<textarea v-model="first" maxlength="80" rows="2" placeholder="填写主食、配菜或汤品" required/></label>
        <label class="field">B 餐<textarea v-model="second" maxlength="80" rows="2" placeholder="提供另一种搭配" required/></label>
        <p v-if="warning" class="error" role="alert">{{warning}}</p>
        <button class="btn" :disabled="busy||!first.trim()||!second.trim()">确认发布</button>
      </form>
    </Modal>
    <Modal v-if="confirming" :title="confirming.choice==='CANCEL'?'确认退餐':'确认餐食'" @close="close">
      <div class="stack">
        <p>{{current?.name}} · {{current?.bed}} 床</p>
        <h3>{{dateLabel}} {{title}}</h3>
        <p v-if="confirming.choice==='CANCEL'">取消后本餐不再为您备餐。</p>
        <template v-else>
          <p>{{confirming.choice==='FIRST'?'A 餐 · '+confirming.menu.first:'B 餐 · '+confirming.menu.second}}</p>
          <p v-if="preferences?.loading" role="status" class="muted">正在核对最新忌口…</p>
          <p v-else-if="!preferences?.saved" class="caution">暂时无法读取喜好，请当面确认忌口。</p>
          <p v-else-if="preferences.saved.avoidances" class="caution"><strong>忌口和注意事项</strong><br>{{preferences.saved.avoidances}}</p>
        </template>
        <p v-if="warning" class="error" role="alert">{{warning}}</p>
        <button class="btn" :disabled="busy || (confirming.choice!=='CANCEL' && preferences?.loading)" @click="save">{{confirming.choice==='CANCEL'?'确认退餐':confirming.previous==='NONE'?'确认订餐':'确认换餐'}}</button>
      </div>
    </Modal>
  </div>
</template>

<style scoped>
.meals{gap:20px}
.heading,.heading>.row{flex-wrap:wrap}
.week{padding:0;overflow:hidden}
.intro{background:linear-gradient(90deg,#fff7e4 10%,#fff7e4f5 32%,#fff7e480 67%,#fff7e411),url('../assets/tea.webp') center 55%/cover;color:#5e4524;padding:24px 26px;gap:16px}
.intro p{margin-top:5px;font-size:.94em}
.days{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:8px;padding:12px}
.days button{display:grid;justify-items:center;gap:1px;padding:8px 0;color:var(--sub);border-radius:14px}
.days button:hover,.option.ordered{background:var(--soft)}
.days button[aria-pressed=true]{background:var(--g);color:white}
.days i{height:5px;width:5px;border-radius:50%}
.dot{background:currentColor}
.days b{font-size:1.27em}.days span{font-size:.92em}
.servings{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}
.meal{display:flex;flex-direction:column;gap:12px;overflow-wrap:anywhere}
.meal-header{gap:13px;padding:0 0 4px}
.meal-header p{font-size:.9em}
.meal-header .tag{margin-left:auto}
.period{background:#fff1d7;color:#956018;padding:11px;border-radius:15px}
.meal:nth-child(2) .period{background:#ffebe0;color:#aa4e24}
.meal:nth-child(3) .period{background:#e8ecfa;color:#455d97}
.example{align-self:flex-start;font-size:.86em;color:#785219;background:#fff4db;padding:3px 10px;border-radius:10px}
.option{flex:1;border:1px solid var(--line);padding:15px;border-radius:15px;display:flex;flex-direction:column;gap:9px}
.option b,.option strong{color:var(--g)}
.option.ordered{border-color:#69a98b}
.option .btn{margin-top:auto}
.waiting{flex:1;display:grid;justify-items:center;align-content:center;gap:14px;background:#f8faf7;border-radius:14px;color:var(--sub);padding:22px 8px;min-height:144px}
.cancel{min-height:44px}
.caution{padding:12px 15px;border-radius:14px;background:#fff4e4;color:#713d14;white-space:pre-line;overflow-wrap:anywhere}
.select-resident{grid-template-columns:auto minmax(210px,360px);align-items:center;gap:12px;color:var(--g);font-weight:600}
.large{font-size:20px}.large.extra{font-size:24px}
.large h1{font-size:1.4em}.large h2{font-size:1.2em}.large .btn,.large .link{min-height:52px}
@media(max-width:1150px){.servings{gap:10px}.meal{padding:14px}.meal-header{gap:8px}}
@media(max-width:820px){
  .servings{grid-template-columns:1fr;gap:14px}
  .meal{display:grid;grid-template-columns:repeat(2,minmax(0,1fr))}
  .meal-header,.waiting,.cancel,.example,.replace{grid-column:1/-1}.waiting{min-height:70px}
}
@media(max-width:640px){
  .heading .btn{min-height:42px;font-size:15px}.heading .row{gap:6px}
  .intro{background:#fff5df;padding:15px;gap:11px}.intro p{font-size:15px}
  .select-resident,.meal{grid-template-columns:1fr}
  .days{padding:8px 5px;gap:2px}
  .days button{min-width:0}.days span{font-size:14px}.days button{border-radius:10px}
  .large .days b{font-size:1em}.option{padding:12px}
  .large .heading .btn,.large .heading .link,.large .intro p{font-size:max(18px,.87em);min-height:44px}
  .large .days span{font-size:16px;white-space:nowrap}
}
</style>
