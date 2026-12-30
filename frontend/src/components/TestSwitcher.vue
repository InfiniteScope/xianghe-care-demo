<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Check, ChevronRight, ContactRound, HandHeart, Heart, Search, ShieldCheck, Sun, UsersRound, ChevronLeft } from 'lucide-vue-next'
import { api, RequestError } from '../api'
import { roleTitles, type Me, type Role, type TestAccount } from '../types'
import Modal from './Modal.vue'

const props=defineProps<{me:Me}>()
const localDemo=['127.0.0.1','localhost'].includes(window.location.hostname)
const emit=defineEmits<{close:[],select:[user:Me]}>()
const icons={elder:Sun,family:Heart,desk:ContactRound,care:HandHeart,admin:ShieldCheck}
const roles:Role[]=['elder','family','desk','care','admin']
const abilities={elder:'查看本人资料、申请核对及撤权',family:'只读本人获授权的内容',desk:'办理入住退住、开户、核验及代查',care:'服务分配给自己的长者，登记护理',admin:'院务、分工和账号管理'}
const accounts=ref<TestAccount[]>([])
const loading=ref(false)
const busy=ref(false)
const error=ref('')
const query=ref('')
const role=ref<Role|''>('')
const group=ref('')
const page=ref(1)
const size=8
const current=computed(()=>accounts.value.find(a=>a.id===props.me.id))
const sameFamily=computed(()=>new Set(current.value?.links.map(r=>r.personId)))
const pages=computed(()=>Math.max(1,Math.ceil(results.value.length/size)))
const codes=(id:number)=>'P'+String(id).padStart(4,'0')
const favorites=['elder','family','desk','care','admin']
const results=computed(()=>{
  const q=query.value.toLowerCase().trim()
  return accounts.value.filter(a=>{
    if(role.value && role.value!==a.role) return false
    if(group.value==='linked' && !a.links.some(r=>sameFamily.value.has(r.personId))) return false
    if(group.value==='multiple' && a.links.length<2) return false
    if(group.value==='siblings' && !a.links.some(r=>multi.value.has(r.personId))) return false
    if(['CARE','PROFILE','NONE'].includes(group.value) &&
      (a.role!=='family'||(group.value==='NONE' ? a.links.some(l=>l.scope) : !a.links.some(l=>l.scope===group.value)))) return false
    return !q || [a.name,a.siteName,roleTitles[a.role],a.username,...a.links.flatMap(l=>[l.bed,l.name,codes(l.personId)])]
      .some(value=>value?.toLowerCase().includes(q))
  })
})
const multi=computed(()=>{
  const seen=new Set<number>(), many=new Set<number>()
  for(const a of accounts.value) if(a.role==='family') for(const link of a.links) {
    if(seen.has(link.personId)) many.add(link.personId)
    seen.add(link.personId)
  }
  return many
})
const rows=computed(()=>results.value.slice((page.value-1)*size,page.value*size))
watch([role,query,group],()=>page.value=1)
function filter(next:string){
  role.value=''
  group.value=next
  query.value=''
}
function label(a:TestAccount){
  if(a.role==='admin') return a.supervisor?'兼护理主管':'院务管理'
  if(a.role==='desk') return '接待与开户'
  if(a.role==='care') return '照护与登记'
  if(!a.links.length) return '无关联长者'
  return a.links.map(l=>a.role==='elder' ? codes(l.personId)+' · '+(l.bed||'已退住') :
    l.name+' · '+(l.scope==='CARE'?'护理摘要':l.scope==='PROFILE'?'仅档案':'未授权')).join(' / ')
}
async function refresh(){
  loading.value=true
  error.value=''
  try {
    const list=await api<TestAccount[]>('/tester/accounts')
    const rank=(a:TestAccount)=>favorites.includes(a.username)?favorites.indexOf(a.username):5
    accounts.value=list.sort((a,b)=>rank(a)-rank(b)||a.id-b.id)
    page.value=1
  } catch(e){ error.value=(e as Error).message }
  finally{loading.value=false}
}
async function select(account:TestAccount) {
  if(busy.value) return
  if(account.id===props.me.id) return emit('close')
  busy.value=true
  error.value=''
  try { emit('select',await api<Me>('/tester/switch',{username:account.username})) }
  catch(e){
    if(!(e instanceof RequestError)||![400,401,403].includes(e.status)) {
      location.reload()
      return
    }
    error.value=e.message
  } finally { busy.value=false }
}
onMounted(refresh)
</script>

<template>
  <Modal title="切换测试身份" @close="!busy && emit('close')">
    <div class="identity-picker">
      <div class="current split">
        <div>
          <strong>{{me.siteName}} · {{me.name}} / {{roleTitles[me.role]}}</strong>
          <p>{{abilities[me.role]}}{{me.supervisor?'，可复核换岗或退住后的护理异议':''}}</p>
        </div>
        <button v-if="sameFamily.size" type="button" class="row related" :aria-pressed="group==='linked'" @click="filter(group==='linked'?'':'linked')"><UsersRound :size="17"/>同一家庭</button>
      </div>
      <p class="warning">{{ localDemo ? '操作会写入本机模拟库，切换前请保存已填写的内容。' : '操作将保存到共享模拟库，其他组员可见。请勿填写真实资料。' }}</p>
      <div class="filters">
        <label class="lookup"><Search :size="18"/><input v-model="query" type="search" aria-label="搜索测试身份" placeholder="姓名 / 账号 / 床号" title="还支持按院区、长者姓名、档案号搜索"/></label>
        <select v-model="group" aria-label="筛选测试场景" @change="role=''">
          <option value="">全部场景</option>
          <option v-if="sameFamily.size" value="linked">同一家庭</option>
          <option value="multiple">照看多位长者</option>
          <option value="siblings">多位家属</option>
          <option value="CARE">护理摘要</option>
          <option value="PROFILE">仅基本档案</option>
          <option value="NONE">未授权家属</option>
        </select>
      </div>
      <div class="roles">
        <button :aria-pressed="!role" @click="role=''">全部 <small>{{accounts.length}}</small></button>
        <button v-for="key in roles" :key="key" :aria-pressed="role===key" @click="role=key">
          {{key==='admin'?'管理员':roleTitles[key]}} <small>{{accounts.filter(a=>a.role===key).length}}</small>
        </button>
      </div>
      <div v-if="error" class="error split" role="alert">{{error}}<button class="link" @click="refresh">刷新</button></div>
      <div v-if="loading" class="empty">正在核对模拟身份…</div>
      <div v-else-if="!rows.length" class="empty">没有符合条件的身份。<button @click="filter('')" class="link">清除筛选</button></div>
      <div v-else class="options">
        <button v-for="account in rows" :key="account.id" :disabled="busy" :data-account="account.username"
          :aria-pressed="account.id===me.id" class="option row" @click="select(account)">
          <span :class="['icon',account.role]"><component :is="icons[account.role]" :size="21"/></span>
          <span class="who">
            <span class="line"><strong>{{account.name}}</strong><small>{{account.username}}</small></span>
            <span class="line secondary">{{roleTitles[account.role]}} · {{label(account)}}</span>
          </span>
          <Check v-if="account.id===me.id" :size="18" aria-label="当前身份"/>
          <ChevronRight v-else :size="17" aria-hidden="true"/>
        </button>
      </div>
      <div class="split footer">
        <span>共 {{results.length}} 人</span>
        <div class="row"><button aria-label="上一页" :disabled="page===1" @click="page--"><ChevronLeft :size="19"/></button>
          {{page}} / {{pages}}
          <button aria-label="下一页" :disabled="page>=pages" @click="page++"><ChevronRight :size="19"/></button></div>
      </div>
    </div>
  </Modal>
</template>
<style scoped>
.identity-picker{font-size:15px}
.current{padding:12px 15px;background:linear-gradient(120deg,#e6f3eb,#f6f7e8);border-radius:15px}
.current strong{color:var(--strong);font-size:16px}
.current p{color:var(--sub);font-size:14px}
.related{border:1px solid #b6d9ca;background:#ffffffbd;padding:9px 11px;border-radius:12px;color:var(--g);white-space:nowrap;flex-shrink:0;font-weight:600;gap:6px}
.warning{font-size:13px;color:#865715;margin:9px 0 13px}
.filters{display:grid;grid-template-columns:minmax(0,1fr) 165px;gap:9px}
.lookup{position:relative;min-width:0}
.lookup input::placeholder{font-size:14px}
.lookup svg{position:absolute;left:13px;top:14px;color:var(--sub)}
.lookup input[type=search]{padding-left:39px;font-size:16px}
.filters select{font-size:14px}
.roles{display:flex;flex-wrap:wrap;gap:6px;margin:12px 0}
.roles button{border-radius:10px;min-height:36px;padding:5px 11px;background:var(--bg);font-size:14px}
.roles small{opacity:.8}
.roles button[aria-pressed=true],.related[aria-pressed=true]{background:var(--g);color:white}
.options{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}
.option{padding:10px 12px;border:1px solid var(--line);border-radius:15px;text-align:left}
.option[aria-pressed=true],.option:not(:disabled):hover{background:#eff9f3;border-color:#80b59e;color:var(--g)}
.option:active{transform:scale(.99)}
.icon{display:grid;place-items:center;width:38px;height:38px;border-radius:12px;background:var(--soft);color:var(--g);flex-shrink:0}
.elder{background:#ffefd1;color:#9d5718}.family{background:#fce6e1;color:#b45643}
.desk{background:#e6f0fe;color:#3e6496}.admin{background:#f0ebfc;color:#6d54a1}
.who{flex:1;min-width:0}
.line{display:block;overflow-wrap:anywhere}
.line small{font-size:13px;color:var(--sub);margin-left:7px}
.secondary{font-size:13px;color:var(--sub);line-height:1.4}
.footer{margin-top:12px;color:var(--sub);font-size:14px}
.footer button{width:40px;height:40px;display:grid;place-items:center;border-radius:12px;background:var(--bg)}
@media(max-width:660px){
  .roles{display:grid;grid-template-columns:repeat(3,1fr);gap:5px;margin:8px 0}
  .roles button{padding:4px}
  .option{padding:8px;gap:7px}
  .icon{width:32px;height:32px}
  .current{padding:10px;gap:6px}
  .current strong{font-size:14px}.current p,.warning{font-size:12px}
  .related{font-size:13px;padding:7px}
  .filters{grid-template-columns:minmax(0,1fr) 122px;gap:6px}
  .filters select{padding:6px}
}
@media(max-width:540px){
  .options{grid-template-columns:minmax(0,1fr);gap:5px}
  .filters{grid-template-columns:minmax(0,1fr) 114px}
  .lookup input[type=search]{padding-left:27px;padding-right:3px}.lookup svg{left:6px;width:16px}
  @media(max-width:355px){.filters{grid-template-columns:minmax(0,1fr) 96px}.lookup input::placeholder{font-size:12px}}
}
@media(max-height:520px) and (min-width:541px){
  .current{padding:5px 9px}.current p{display:none}
  .warning{margin:5px 0}.roles{display:flex;gap:5px;margin:6px 0}
  .roles button{padding:4px 9px;min-height:32px}
}
</style>
