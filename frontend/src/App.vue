<script setup lang="ts">
import { computed, defineAsyncComponent, onMounted, ref } from 'vue'
import { BedDouble, CalendarDays, ChevronDown, ClipboardList, ContactRound, HandHeart, Heart,
  History, House, IdCard, LayoutDashboard, LogOut, MessageSquareText, ScrollText, Sun, Users } from 'lucide-vue-next'
import Login from './components/Login.vue'
import type { Me, Role } from './types'
import { api, notice, toast } from './api'

const Desk = defineAsyncComponent(()=>import('./views/Desk.vue'))
const Staff = defineAsyncComponent(()=>import('./views/Staff.vue'))
const Client = defineAsyncComponent(()=>import('./views/Client.vue'))
const titles = {desk:'前台',care:'护理员',admin:'院方管理员',family:'家属',elder:'长者'}
type Tab = [string,string,typeof House]
const nav:Record<Role,Tab[]> = {
  desk:[['home','房间床位',BedDouble],['people','长者档案',ContactRound],['events','入退住记录',History]],
  care:[['home','我的长者',HandHeart],['records','护理记录',ClipboardList],['requests','更正申请',MessageSquareText]],
  admin:[['home','院务概览',LayoutDashboard],['people','长者档案',ContactRound],['rooms','房间床位',BedDouble],
    ['records','护理记录',ClipboardList],['staff','员工管理',Users],['events','操作日志',ScrollText]],
  elder:[['home','今天的照护',Sun],['calendar','往日记录',History],['profile','我的信息',IdCard]],
  family:[['home','家人近况',House],['calendar','照护日历',CalendarDays],['profile','亲情关系',Heart]]
}
const me = ref<Me>()
const menu = ref(false)
const today = () => new Date().toLocaleDateString('zh-CN', { timeZone:'Asia/Shanghai',month:'long',day:'numeric',weekday:'short' })
const date = ref(today())
const ready = ref(false)
const page = ref('home')
const client = computed(()=> me.value?.role==='elder'||me.value?.role==='family')
const items = computed(()=>me.value ? nav[me.value.role] : [])
const panel = computed(()=>client.value ? Client : me.value?.role==='desk'?Desk:Staff)
const changes = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('xianghe-session')

function navigate(target:string) {
  menu.value = false
  if(!items.value.some(t=>t[0]===target)) target='home'
  page.value = target
  if(location.hash!=='#'+target) history.replaceState(null,'','#'+target)
  document.title = (items.value.find(t=>t[0]===target)?.[1] ?? '首页') + ' · 祥和颐养中心'
  window.scrollTo(0,0)
}
function clear() {
  me.value=undefined
  menu.value=false
  page.value='home'
  history.replaceState(null,'',location.pathname)
  document.title='祥和颐养中心'
}
function login(user:Me){
  me.value = user
  navigate('home')
  changes?.postMessage('reset')
}
async function logout() {
  try {
    await api('/logout',{})
    changes?.postMessage('reset')
    clear()
  } catch(e) { toast((e as Error).message) }
}
onMounted(async()=>{
  window.addEventListener('focus',()=>{date.value=today()})
  window.setInterval(()=>{date.value=today()},60000)
  window.addEventListener('session-expired',()=>{ if(me.value){clear();toast('会话已结束，请重新登录')} })
  changes?.addEventListener('message',()=>{ if(me.value){ clear(); toast('其他标签页更换了账号，请重新登录') } })
  try {
    me.value=await api<Me>('/me')
    navigate(location.hash.slice(1))
  } catch { clear() } finally { ready.value=true }
})
</script>

<template>
  <div v-if="!ready" class="empty">正在进入祥和颐养中心…</div>
  <Login v-else-if="!me" @login="login" />
  <div v-else class="frame" :class="{client,elder:me.role==='elder'}" @click="menu=false" @keydown.esc="menu=false">
    <header>
      <div class="brand row"><img src="/leaf.svg" alt="" width="37" height="37"/>祥和颐养中心</div>
      <span class="campus">{{ me.siteName }}</span>
      <span v-if="!client" class="today row"><CalendarDays :size="17" />{{date}}</span>
      <div class="account">
        <button class="row open" :aria-expanded="menu" @click.stop="menu=!menu">
          <span class="avatar">{{ me.name.slice(0,1) }}</span><span class="role">{{titles[me.role]}}</span>
          <strong>{{me.name}}</strong><ChevronDown :size="17"/>
        </button>
        <div class="account-menu" v-if="menu">
          <b>{{ me.name }} · {{ titles[me.role] }}</b>
          <p v-if="me.supervisor" class="muted">兼护理主管</p>
          <p class="muted">{{ me.siteName }}　{{ me.username }}</p>
          <button @click="logout" class="row"><LogOut :size="20"/>退出登录</button>
        </div>
      </div>
    </header>
    <nav aria-label="功能导航">
      <div v-if="!client" class="nav-label">{{ me.role==='desk' ? '前台接待' : me.role==='admin' ? '院务管理' : '护理工作' }}</div>
      <button v-for="[key,label,icon] in items" :key="key" :aria-current="key===page?'page':undefined"
        :class="{active:key===page}" @click="navigate(key)">
        <component :is="icon" :size="22"/><span>{{ label }}</span>
      </button>
      <svg v-if="!client" class="hills" viewBox="0 0 224 188" aria-hidden="true">
        <circle cx="154" cy="42" r="21" fill="#ebc582" opacity=".87"/>
        <path d="M0 91Q50 42 94 70T224 54V188H0" fill="#397565"/>
        <path d="M0 72C68 58 84 144 224 79V188H0" fill="#245f50"/>
        <path d="M0 123Q62 140 126 103T224 96V188H0" fill="#1a5246"/>
        <path d="M0 132Q55 159 132 116T224 108M0 140Q56 167 133 124T224 116M0 148Q58 175 134 132T224 124" stroke="#ebc582" fill="none" opacity=".28"/>
        <path d="M44 41q7-2 10 3q3-7 10-8m10-11q5-2 8 2q2-5 8-6" fill="none" stroke="#d7e6d8" stroke-linecap="round"/>
      </svg>
    </nav>
    <main><component :is="panel" :key="me.id+':'+page" :page="page" :me="me" @navigate="navigate"/></main>
  </div>
  <Transition name="toast"><div v-if="notice" class="toast" role="status">{{notice}}</div></Transition>
</template>

<style scoped>
.frame{--bar:73px;--side:214px;min-height:100dvh}
header{display:flex;align-items:center;gap:16px;position:sticky;top:0;z-index:10;height:var(--bar);padding:0 32px 0 23px;background:#fff;border-bottom:1px solid var(--line)}
.brand{font-family:var(--serif);font-weight:800;letter-spacing:1px;font-size:21px;color:var(--strong);gap:7px}
.campus{border-left:1px solid var(--line);padding-left:16px;color:var(--sub);font-size:15px}
.today{margin-left:auto;color:var(--sub);gap:7px;font-size:14px}
.today+.account{margin-left:4px;padding-left:20px;border-left:1px solid var(--line)}
.account{position:relative;margin-left:auto}
.avatar{display:grid;place-items:center;width:39px;height:39px;border-radius:50%;font-size:14px;font-weight:650;color:var(--g);background:var(--soft)}
.role{color:var(--sub);font-size:14px}
.account-menu{position:absolute;right:0;top:calc(100% + 12px);width:224px;border-radius:17px;padding:17px 19px 8px;background:white;box-shadow:0 9px 32px #163b2f1c;border:1px solid var(--line)}
.account-menu p{font-size:14px;margin:4px 0 12px}
.account-menu button{width:100%;min-height:48px;border-top:1px solid var(--line);color:var(--g);font-weight:600}
nav{z-index:6;display:flex;position:fixed;inset:var(--bar) auto 0 0;width:var(--side);flex-direction:column;padding:26px 16px;gap:7px;background:white;border-right:1px solid var(--line);overflow:auto}
nav button{display:flex;align-items:center;gap:13px;padding:14px 20px;border-radius:13px;font-size:16px;font-weight:520;color:#50665d}
nav button.active{color:var(--g);font-weight:700;background:var(--soft)}
nav button:hover{background:#f0f7f2}
.nav-label,.hills{display:none}
.open[aria-expanded="true"]>svg{transform:rotate(180deg)}
.open>svg{transition:transform .2s var(--ease)}
.account-menu{animation:appear .2s var(--ease)}
main{margin-left:var(--side);padding:28px clamp(20px,3vw,52px) 54px;min-width:0}
.frame>main>:deep(*){max-width:1180px;margin-inline:auto;animation:appear .24s var(--ease)}
.toast{position:fixed;bottom:calc(90px + env(safe-area-inset-bottom));left:50%;transform:translateX(-50%);border-radius:14px;z-index:30;background:#173e34;color:white;padding:12px 20px;box-shadow:0 5px 20px #0002;max-width:95vw;width:max-content;pointer-events:none}
.toast-enter-active,.toast-leave-active{transition:opacity .18s,transform .22s var(--ease)}
.toast-enter-from,.toast-leave-to{opacity:0;transform:translate(-50%,7px)}
@media(min-width:991px){
.frame:not(.client) nav{padding:27px 15px 0;background:linear-gradient(175deg,#133f37,#174c40 78%);border:0}
.nav-label{display:block;color:#bbd5cc;letter-spacing:.14em;font-size:13px;margin:1px 18px 10px}
.frame:not(.client) nav button{color:#e5f2ed;min-height:50px;border-radius:12px;position:relative}
.frame:not(.client) nav button:hover{background:#ffffff0e}
.frame:not(.client) nav button.active{color:#f7fffa;background:#ffffff1e}
.frame:not(.client) nav button.active svg{color:#f1cf91}
.frame:not(.client) nav button.active::after{content:"";width:5px;height:5px;border-radius:50%;background:#f1cf91;position:absolute;right:16px}
.hills{display:block;width:calc(100% + 30px);margin:auto -15px 0;opacity:.86}
@media(max-height:650px){.hills{display:none}}

.client{--side:0px}
.client header{padding-inline:max(3vw,calc((100% - 1180px)/2))}
.client nav{inset:0 auto auto 50%;transform:translateX(-50%);flex-direction:row;align-items:center;width:auto;height:calc(var(--bar) - 1px);padding:0;z-index:11;border:none}
.client nav button{padding:11px 14px;gap:8px;position:relative}
.client nav button.active{background:transparent}
.client nav button.active::after{content:"";position:absolute;inset:auto 18px -9px;height:3px;border-radius:2px;background:var(--g);animation:grow .2s var(--ease)}
@keyframes grow{from{transform:scaleX(.4);opacity:.1}}
.elder nav button{font-size:19px}
.client .role{display:none}
}
@media(max-width:1150px){.client .campus{display:none}}
@media(max-width:990px){
.frame{--side:0px;--bar:63px}
header{padding:0 18px}
nav{inset:auto 0 0;width:auto;border:0;border-top:1px solid var(--line);flex-direction:row;justify-content:space-evenly;padding:7px 6px calc(7px + env(safe-area-inset-bottom));gap:1px}
nav button{flex:1;max-width:180px;flex-direction:column;gap:3px;justify-content:center;line-height:1.35;font-size:14px;padding:6px 1px;border-radius:11px}
.elder nav button{font-size:17px}
main{padding:20px 16px calc(98px + env(safe-area-inset-bottom))}
}
@media(max-width:780px){.today{display:none}.today+.account{margin-left:auto;border:0;padding:0}}
@media(max-width:580px){
header{gap:6px;padding:0 13px}.brand{font-size:17px;gap:4px}.brand img{width:30px}
.role,.campus{display:none}.open{gap:5px;font-size:15px}.avatar{width:32px;height:32px;font-size:12px}
nav:has(> button:nth-child(6)) button{font-size:12px}
}
@media(max-width:360px){.avatar{display:none}.brand{font-size:16px}nav:has(> button:nth-child(6)) button{max-width:43px}}
@media(max-height:535px) and (orientation:landscape) and (max-width:990px){
.frame{--bar:48px}header{position:relative}
nav{inset:0 0 auto;position:sticky;padding:4px;background:#fff;border-bottom:1px solid var(--line)}
nav button{flex-direction:row;font-size:14px;min-height:40px;gap:6px}
nav button svg{width:17px}.elder nav button{font-size:16px}
main{padding:15px 18px 35px}
}
</style>
