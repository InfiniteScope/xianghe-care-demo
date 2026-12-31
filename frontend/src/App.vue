<script setup lang="ts">
import { computed, defineAsyncComponent, nextTick, onMounted, onBeforeUnmount, ref } from 'vue'
import { BedDouble, CalendarDays, ChevronDown, ClipboardList, ContactRound, FlaskConical, HandHeart, Heart,
  ChevronRight, CloudOff, History, House, IdCard, KeyRound, LayoutDashboard, LogOut, ShieldCheck, MessageSquareText, ScrollText, Sun, Users,
  Soup, Footprints, Grid2X2, HeartHandshake } from 'lucide-vue-next'
import Login from './components/Login.vue'
import { roleTitles as titles, type Me, type Role } from './types'
import { api, notice, RequestError, toast } from './api'
import { extra } from './elderText'
import { lazyPage } from './lazyPage'
import PageState from './components/PageState.vue'

const Desk = lazyPage(()=>import('./views/Desk.vue'))
const Staff = lazyPage(()=>import('./views/Staff.vue'))
const Client = lazyPage(()=>import('./views/Client.vue'))
const Accounts = lazyPage(()=>import('./views/staff/Accounts.vue'))
const Meals = lazyPage(()=>import('./views/Meals.vue'))
const Outings = lazyPage(()=>import('./views/Outings.vue'))
const CarePlans = lazyPage(()=>import('./views/CarePlans.vue'))
const Modal = defineAsyncComponent(()=>import('./components/Modal.vue'))
const more = ref(false)
const PasswordDialog = defineAsyncComponent(()=>import('./components/PasswordDialog.vue'))
const changePassword=ref(false)
const TestSwitcher = defineAsyncComponent(()=>import('./components/TestSwitcher.vue'))
const switching = ref(false)
type Tab = [string,string,typeof House]
const nav:Record<Role,Tab[]> = {
  desk:[['home','房间床位',BedDouble],['people','长者档案',ContactRound],['events','入退住记录',History]],
  care:[['home','我的长者',HandHeart],['records','护理记录',ClipboardList],['requests','更正申请',MessageSquareText]],
  admin:[['home','院务概览',LayoutDashboard],['people','长者档案',ContactRound],['rooms','房间床位',BedDouble],
    ['records','护理记录',ClipboardList],['staff','员工管理',Users],['accounts','账号中心',ShieldCheck],['events','操作日志',ScrollText]],
  elder:[['home','今天的照护',Sun],['calendar','往日记录',History],['profile','我的信息',IdCard]],
  family:[['home','家人近况',House],['calendar','照护日历',CalendarDays],['profile','亲情关系',Heart]]
}
const me = ref<Me>()
const menu = ref(false)
const today = () => new Date().toLocaleDateString('zh-CN', { timeZone:'Asia/Shanghai',month:'long',day:'numeric',weekday:'short' })
const date = ref(today())
const ready = ref(false)
const offline = ref(!navigator.onLine)
const entryError = ref('')
const intent = ref('')
const accountButton = ref<HTMLButtonElement>()
const content = ref<HTMLElement>()
const workspace = computed(()=>me.value?.role==='desk' ? '前台接待' : me.value?.role==='admin' ? '院务管理' : '护理工作')
const currentTitle = computed(()=>items.value.find(([id])=>id===page.value)?.[1])
function group(key: string) {
  if (key==='home') return workspace.value
  if (key==='staff') return '人员与权限'
  if (key==='meals') return '生活服务'
  return ''
}
function closeMenu() {
  if(!menu.value) return
  menu.value=false
  accountButton.value?.focus()
}
function leaveAccount(event:FocusEvent) {
  if (event.relatedTarget && !(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node)) menu.value=false
}
function focusMain() {
  content.value?.focus({preventScroll:true})
}
const page = ref('home')
const client = computed(()=> me.value?.role==='elder'||me.value?.role==='family')
const items = computed<Tab[]>(()=>{
  if(!me.value) return []
  const role = me.value.role
  const list = [...nav[role]]
  list.push(['meals',role==='admin'?'膳食管理':'一周菜谱',Soup])
  if(role==='elder'||role==='admin'||role==='care') list.push(['care-plans','护理套餐',HeartHandshake])
  if(role!=='family') list.push(['outings','外出登记',Footprints])
  return list
})
const isExtra = computed(()=>items.value.slice(4).some(([key])=>key===page.value))
const panel = computed(()=>{
  if (page.value==='meals') return Meals
  if (page.value==='outings') return Outings
  if (page.value==='care-plans') return CarePlans
  return client.value ? Client : me.value?.role==='desk'?Desk:page.value==='accounts'?Accounts:Staff
})
const changes = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('xianghe-session')

function navigate(target:string, filter = '') {
  intent.value = filter
  menu.value = false
  more.value = false
  if(!items.value.some(t=>t[0]===target)) target='home'
  page.value = target
  if(location.hash!=='#'+target) history.replaceState(null,'','#'+target)
  document.title = (items.value.find(t=>t[0]===target)?.[1] ?? '首页') + ' · 祥和颐养中心'
  window.scrollTo(0,0)
  nextTick(focusMain)
}
function clear() {
  more.value=false
  changePassword.value=false
  me.value=undefined
  switching.value=false
  notice.value=''
  menu.value=false
  page.value='home'
  history.replaceState(null,'',location.pathname)
  document.title='祥和颐养中心'
}
function login(user:Me){
  switching.value = !me.value && user.testMode
  notice.value = ''
  me.value = user
  navigate('home')
  changes?.postMessage('reset')
}
function changed(){
  clear()
  changes?.postMessage('reset')
  toast('密码已修改，请用新密码登录')
}
async function logout() {
  try {
    await api('/logout',{})
    changes?.postMessage('reset')
    clear()
  } catch(e) { toast((e as Error).message) }
}
let generation = 0
let clock:number
function tick(){ date.value=today() }
function connection(){ offline.value=!navigator.onLine }
function resetSession(otherTab=false){
  generation++
  const hadSession = !!me.value
  clear()
  ready.value=true
  entryError.value=''
  if(hadSession) toast(otherTab?'其他标签页更换了账号，请重新登录':'会话已结束，请重新登录')
}
function expired(){ resetSession() }
function switched(){ resetSession(true) }
async function restore(){
  const attempt=++generation
  entryError.value=''
  ready.value=false
  try {
    const session = await api<Me>('/me')
    if(attempt!==generation) return
    me.value=session
    ready.value=true
    navigate(location.hash.slice(1))
  } catch(e) {
    if(attempt!==generation) return
    if(e instanceof RequestError && e.status===401){
      clear()
      ready.value=true
    } else {
      entryError.value = '暂时无法确认登录状态。请检查网络或稍后重试，原来的页面会保留。'
    }
  }
}
onMounted(()=>{
  window.addEventListener('focus',tick)
  window.addEventListener('session-expired',expired)
  window.addEventListener('offline',connection)
  window.addEventListener('online',connection)
  changes?.addEventListener('message',switched)
  clock=window.setInterval(tick,60000)
  void restore()
})
onBeforeUnmount(()=>{
  generation++
  clearInterval(clock)
  window.removeEventListener('focus',tick)
  window.removeEventListener('session-expired',expired)
  window.removeEventListener('offline',connection)
  window.removeEventListener('online',connection)
  changes?.close()
})
</script>

<template>
  <main v-if="!ready" class="entry-state">
    <PageState v-if="entryError" state="error" title="暂时无法连接中心" :hint="entryError" action="重新连接" @retry="restore"/>
    <PageState v-else state="loading" title="正在进入祥和颐养中心…"/>
  </main>
  <Login v-else-if="!me" @login="login" />
  <div v-else class="frame" :class="{client,elder:me.role==='elder',extra:me.role==='elder' && extra}" @click="menu=false" @keydown.esc="closeMenu">
    <button type="button" class="skip" @click="focusMain">跳到主要内容</button>
    <header>
      <button v-if="me.testMode" class="row test-switch" aria-label="测试模式 切换身份" aria-haspopup="dialog" @click="switching=true">
        <FlaskConical :size="18"/>测试模式<span>切换身份</span><ChevronDown :size="16"/>
      </button>
      <div v-else class="brand row"><img src="/leaf.svg" alt="" width="37" height="37"/>祥和颐养中心</div>
      <span class="campus" :title="me.siteName">{{ me.siteName }}</span>
      <div v-if="!client" class="breadcrumb row">
        <ChevronRight :size="15"/>{{ workspace }}<ChevronRight :size="15"/><strong>{{ currentTitle }}</strong>
      </div>
      <nav aria-label="功能导航" :class="{extended:items.length>5}">
        <div v-if="!client" class="side-brand">
          <img src="/leaf.svg" alt="" width="36" height="36"/>祥和颐养中心
        </div>
        <template v-for="([key,label,icon],index) in items" :key="key">
          <div v-if="!client && group(key)" class="nav-label">{{ group(key) }}</div>
          <button :aria-current="key===page?'page':undefined" :data-extra="index>=4" :aria-label="label"
            :class="{active:key===page}" @click="navigate(key)">
            <component :is="icon" :size="21" aria-hidden="true"/>
            <span :data-compact="label==='今天的照护'?'今日照护':label==='入退住记录'?'入退记录':undefined">{{ label }}</span>
          </button>
        </template>
        <button v-if="items.length>5" type="button" class="more" :class="{active:isExtra}" :aria-current="isExtra?'page':undefined"
          :aria-label="isExtra?'更多，当前页面为'+currentTitle:'更多'" aria-haspopup="dialog" @click="more=true">
          <Grid2X2 :size="22"/><span>更多</span>
        </button>
        <div v-if="!client" class="hills" aria-hidden="true"></div>
      </nav>
      <span v-if="!client" class="today row"><CalendarDays :size="17" />{{date}}</span>
      <div class="account" @focusout="leaveAccount">
        <button ref="accountButton" class="row open" :aria-expanded="menu" @click.stop="menu=!menu">
          <span class="avatar">{{ me.name.slice(0,1) }}</span><span class="role">{{titles[me.role]}}</span>
          <strong :title="me.name">{{me.name}}</strong><ChevronDown :size="17"/>
        </button>
        <div class="account-menu" v-if="menu">
          <b>{{ me.name }} · {{ titles[me.role] }}</b>
          <p v-if="me.supervisor" class="muted">兼护理主管</p>
          <p class="muted">{{ me.siteName }}　{{ me.username }}</p>
          <button v-if="!me.testMode" class="row" @click="changePassword=true"><KeyRound :size="19"/>修改密码</button>
          <button @click="logout" class="row"><LogOut :size="20"/>退出登录</button>
        </div>
      </div>
    </header>
    <main ref="content" tabindex="-1" :aria-label="currentTitle">
      <div v-if="offline" role="alert" class="network row">
        <CloudOff :size="20"/>网络已断开。请联网后核对最新内容，未确认的操作不会自动重试。
      </div>
      <component :is="panel" :key="me.id+':'+page+':'+intent" :page="page" :me="me" v-bind="panel===Staff ? {intent} : {}" @navigate="navigate"/>
    </main>
    <Modal v-if="more" :title="client?'更多服务':'更多院务'" @close="more=false">
      <div class="shortcuts">
        <button v-for="[key,label,icon] in items.slice(4)" :key="key" class="btn" :aria-current="key===page?'page':undefined" :class="{outline:key!==page}" @click="navigate(key)">
          <component :is="icon" :size="20"/>{{label}}
        </button>
      </div>
    </Modal>
    <PasswordDialog v-if="changePassword" change :username="me.username" @done="changed" @close="changePassword=false"/>
    <TestSwitcher v-if="me.testMode && switching" :me="me" @close="switching=false" @select="login"/>
  </div>
  <Transition name="toast"><div v-if="notice" class="toast" role="status">{{notice}}</div></Transition>
</template>

<style scoped>
.entry-state{min-height:100dvh;padding:18px;display:grid;place-items:center;margin:0}
.entry-state section{width:min(420px,100%)}
.skip{position:fixed;top:8px;left:8px;z-index:50;padding:10px;background:var(--paper);border-radius:var(--radius-sm);transform:translateY(-150%)}
.skip:focus{transform:none}
.frame>main:focus{outline:none}
.frame>main>.network{margin-bottom:var(--gap);background:var(--accent-soft);color:var(--accent);padding:12px 16px;border-radius:var(--radius-md)}
.frame.elder.extra .network{font-size:22px}
.frame{--bar:70px;--side:220px;min-height:100dvh}
header{display:flex;align-items:center;gap:14px;position:sticky;top:0;z-index:10;height:var(--bar);padding:0 32px 0 23px;background:var(--paper);border-bottom:1px solid var(--line)}
.test-switch{border:1px solid #e6c893;border-radius:14px;background:#fff6e2;color:#79450f;font-size:14px;font-weight:600;gap:7px;min-height:44px;padding:0 12px;white-space:nowrap}
.test-switch span{padding-left:9px;margin-left:2px;border-left:1px solid #dfc499}
.test-switch:hover{background:#ffedc6}
@media(max-width:380px){.test-switch{font-size:13px;gap:4px;padding:0 8px}}
.brand{font-family:var(--serif);font-weight:800;letter-spacing:1px;font-size:21px;color:var(--strong);gap:7px}
.campus{border-left:1px solid var(--line);padding-left:16px;color:var(--sub);font-size:15px;max-width:9em;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.test-switch,.brand{flex:none;white-space:nowrap}
.today{margin-left:auto;color:var(--sub);gap:7px;font-size:14px}
.today+.account{margin-left:4px;padding-left:20px;border-left:1px solid var(--line)}
.account{position:relative;margin-left:auto;min-width:0;z-index:12}
.open{max-width:100%;white-space:nowrap;border-radius:12px}
.open:hover{color:var(--g)}
.open strong{overflow:hidden;text-overflow:ellipsis}
.avatar,.role{flex:none}
.avatar{display:grid;place-items:center;width:39px;height:39px;border-radius:50%;font-size:14px;font-weight:650;color:var(--g);background:var(--soft)}
.role{color:var(--sub);font-size:14px}
.account-menu{max-height:calc(100dvh - var(--bar) - 18px);overflow:auto;overflow-wrap:anywhere;position:absolute;right:0;top:calc(100% + 12px);width:224px;border-radius:17px;padding:17px 19px 8px;background:white;box-shadow:var(--shadow-md);border:1px solid var(--line)}
.account-menu p{font-size:14px;margin:4px 0 12px}
.account-menu button{width:100%;min-height:48px;border-top:1px solid var(--line);color:var(--g);font-weight:600}
nav{z-index:6;display:flex;position:fixed;inset:var(--bar) auto 0 0;width:var(--side);flex-direction:column;padding:26px 16px;gap:7px;background:white;border-right:1px solid var(--line);overflow:auto}
nav button{display:flex;align-items:center;gap:13px;padding:14px 20px;border-radius:13px;font-size:16px;font-weight:520;color:#50665d}
nav button.active{color:var(--g);font-weight:700;background:var(--soft)}
nav button:hover{background:#f0f7f2}
nav button.more{display:none}
.shortcuts{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}
.shortcuts button{padding:14px 5px;font-size:15px}
.elder .shortcuts button{font-size:19px;min-height:58px}
.side-brand,.breadcrumb,.nav-label,.hills{display:none}
.extra .shortcuts button{font-size:22px}
.extra .account-menu{font-size:20px}
.extra .account-menu button{min-height:54px}
.open{min-height:44px}
.more.active{background:var(--soft);color:var(--g)}
.open[aria-expanded="true"]>svg{transform:rotate(180deg)}
.open>svg{transition:transform .2s var(--ease)}
.account-menu{animation:appear .2s var(--ease)}
main{margin-left:var(--side);padding:28px clamp(20px,3vw,52px) 54px;min-width:0}
.frame>main>:deep(*){max-width:1180px;margin-inline:auto;animation:appear .17s var(--ease)}
.toast{position:fixed;bottom:calc(90px + env(safe-area-inset-bottom));left:50%;transform:translateX(-50%);border-radius:14px;z-index:30;background:#173e34;color:white;padding:12px 20px;box-shadow:0 5px 20px #0002;max-width:95vw;width:max-content;pointer-events:none}
.toast-enter-active,.toast-leave-active{transition:opacity .18s,transform .22s var(--ease)}
.toast-enter-from,.toast-leave-to{opacity:0;transform:translate(-50%,7px)}
@media(min-width:991px){
.frame:not(.client) header{margin-left:var(--side);padding-inline:clamp(20px,3vw,52px)}
.frame:not(.client) .brand{display:none}
.frame:not(.client) .campus{border:0;padding:0;font-weight:600;color:var(--ink)}
.breadcrumb{display:flex;font-size:14px;color:var(--sub);white-space:nowrap}
.breadcrumb svg{color:#82988e}
.breadcrumb strong{color:var(--ink)}
.frame:not(.client) nav{inset:0 auto 0 0;padding:0 14px;gap:4px;background:linear-gradient(172deg,#103831,var(--side-ink) 54%,#0d4238);border:0;scrollbar-width:thin}
.side-brand{display:flex;gap:10px;align-items:center;justify-content:center;min-height:var(--bar);border-bottom:1px solid #ffffff24;color:#fffdf4;font:700 20px var(--serif);letter-spacing:.04em}
.side-brand img{padding:3px;background:#fffdf3;border-radius:12px}
.nav-label{display:flex;align-items:center;gap:12px;color:#b7d1c6;letter-spacing:.13em;font-size:13px;margin:18px 14px 5px}
.nav-label::after{content:"";height:1px;background:#ffffff1a;flex:1}
.frame:not(.client) nav button{color:#e3f0eb;min-height:46px;padding:10px 15px;border-radius:var(--radius-sm);position:relative}
.frame:not(.client) nav button:hover{background:#ffffff10}
.frame:not(.client) nav button:focus-visible{outline-color:var(--side-glow)}
.frame:not(.client) nav button.active{color:#fff;background:linear-gradient(94deg,#3f7364,#315d54);box-shadow:inset 0 0 0 1px #ffffff12}
.frame:not(.client) nav button.active svg{color:var(--side-glow)}
.frame:not(.client) nav button.active::after{content:"";width:3px;height:17px;border-radius:3px;background:var(--side-glow);position:absolute;right:12px}
.hills{
  display:block;flex:0 1 296px;min-height:0;margin:auto -14px 0;
  background:url('./assets/courtyard.webp') center 68%/cover;
  mask-image:linear-gradient(transparent,#000 24%);
}
@media(max-height:650px){.hills{display:none}}

.client{--side:0px}
.client header{padding-inline:max(3vw,calc((100% - 1336px)/2))}
/* 院名、导航和账号共享一行空间，院名出现时导航随可用空间移动。 */
.client nav{position:static;flex:0 0 auto;flex-direction:row;align-items:center;width:auto;margin-inline:auto;white-space:nowrap;height:calc(var(--bar) - 1px);padding:0;border:none;background:transparent;overflow:visible}
.client .account{margin-left:0;max-width:230px}
.client nav button{padding:11px 10px;gap:7px;position:relative}
.client nav button.active{background:transparent}
.client nav button.active::after{content:"";position:absolute;inset:auto 18px -9px;height:3px;border-radius:2px;background:var(--g);animation:grow .2s var(--ease)}
@keyframes grow{from{transform:scaleX(.4);opacity:.1}}
.elder nav button{font-size:18px}
.extra nav button{font-size:21px}
.client .role{display:none}
.test-switch~.account .role{display:inline}
}
@media(max-width:1510px){.client .campus{display:none}}
@media(min-width:991px) and (max-width:1350px){
  .frame:not(.client) .test-switch span{display:none}
  .client nav button{padding-inline:6px;gap:5px}
  .client.extra nav button>svg{display:none}
}
@media(min-width:991px) and (max-width:1140px){
  .frame:not(.client) .test-switch~.breadcrumb{display:none}
  .client .brand{font-size:18px;gap:4px;letter-spacing:0}
  .client.extra nav button{font-size:18px}
  .client .avatar{display:none}
}
@media(min-width:991px) and (max-width:1290px){
  .client nav button{padding-inline:6px;gap:5px;font-size:16px}
  .client.elder nav button{font-size:17px}
  .client.elder.extra nav button{font-size:19px}
  .client nav button>svg{display:none}
  .client .test-switch span{display:none}
}
@media(max-width:990px){
.frame{--side:0px;--bar:63px}
header{padding:0 18px}
nav{inset:auto 0 0;width:auto;border:0;border-top:1px solid var(--line);box-shadow:0 -4px 22px #234a3b08;flex-direction:row;justify-content:space-evenly;padding:7px 6px calc(7px + env(safe-area-inset-bottom));gap:1px}
nav button{flex:1;max-width:180px;flex-direction:column;gap:3px;justify-content:center;line-height:1.35;font-size:14px;padding:6px 1px;border-radius:11px}
.elder nav button{font-size:17px}
main{padding:20px 16px calc(98px + env(safe-area-inset-bottom))}
}
@media(max-width:780px){.today{display:none}.today+.account{margin-left:auto;border:0;padding:0}}
@media(max-width:580px){
header{gap:6px;padding:0 13px}.brand{font-size:17px;gap:4px}.brand img{width:30px}
.role,.campus{display:none}.open{gap:5px;font-size:15px}.avatar{width:32px;height:32px;font-size:12px}
.test-switch~.account .open{display:grid;grid-template-columns:minmax(0,1fr) 17px;gap:1px 5px;line-height:1.35;min-height:42px;text-align:right}
.test-switch~.account .avatar{display:none}
.test-switch~.account .role{display:block;grid-area:2/1;font-size:12px}
.test-switch~.account .open svg{grid-area:1/2/3/3}
nav button,.elder nav button{font-size:clamp(13px,3.9vw,16px);letter-spacing:-.015em}
}
@media(max-width:360px){.avatar{display:none}.brand{font-size:16px}}
@media(max-width:990px){
  nav.extended button[data-extra="true"]{display:none}
  nav.extended button.more{display:flex}
  nav span[data-compact]{font-size:0}
  nav span[data-compact]::after{content:attr(data-compact);font-size:clamp(13px,3.9vw,16px)}
  nav button span{white-space:nowrap}
  .elder.extra nav button,.elder.extra nav span[data-compact]::after{font-size:clamp(17px,4.6vw,20px)}
  .elder.extra nav button{min-height:55px}
  .elder.extra nav .more{font-weight:650}
}
@media(max-width:395px){
  .elder.extra nav button{gap:2px}
  .elder.extra nav button span,.elder.extra nav span[data-compact]::after{display:inline-block;white-space:normal;max-width:2.15em;line-height:1.12}
  .elder.extra nav button span[data-compact]{max-width:none}
  .elder.extra nav .more span{line-height:2.24}
  .elder.extra nav button svg{width:19px;height:19px}
  .elder.extra main{padding-bottom:calc(116px + env(safe-area-inset-bottom))}
}
@media(max-height:535px) and (orientation:landscape) and (max-width:990px){
.frame{--bar:48px}
header{display:grid;grid-template-columns:auto auto 1fr auto;grid-template-rows:var(--bar) auto;row-gap:0;top:calc(-1 * var(--bar));height:auto}
.account{grid-area:1/4/2/5}
.today{grid-area:1/3/2/4}
nav{position:static;grid-area:2/1/3/-1;padding:4px 0;background:#fff;box-shadow:none}
nav button{flex-direction:row;font-size:14px;min-height:40px;gap:6px}
nav button svg{width:17px}.elder nav button{font-size:16px}
.extra nav button,.extra nav span[data-compact]::after{font-size:17px}
.elder.extra nav button{min-height:44px}
main{padding:15px 18px 35px}
}
@media(max-height:535px) and (orientation:landscape) and (max-width:635px){
  nav button svg{display:none}
  header{column-gap:6px}
}
</style>
