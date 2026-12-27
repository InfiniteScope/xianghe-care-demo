"""Build a standalone review gallery using the actual 0.2.0 browser captures."""
from pathlib import Path
from base64 import b64encode
import json

root = Path(__file__).resolve().parents[1]
evidence = root / "docs/一期实施/证据/0.2.0"
gallery = [
    ("长者", "把今天的照护放在手边", "放大文字后依然可以查往日护理、查看入住资料和管理家属授权。", [
        ("大字", "elder-390"), ("特大字", "extra-0-390")]),
    ("家属", "从时间线了解家人的一天", "按实际服务时间看照护摘要。长者撤回授权后，重新访问不再显示原记录。", [
        ("手机", "family-390"), ("桌面", "family-1366"), ("撤权后", "revoked")]),
    ("前台", "两个人填单，只有一人办成", "同床冲突时保留原表单，可直接换床。向家属答复前需回拨核验，退住时逐笔移交差异。", [
        ("桌面", "desk-1366"), ("竖屏", "desk-390"), ("横屏", "desk-844"), ("冲突换床", "conflict"),
        ("核验答复", "answer"), ("退住对账", "checkout")]),
    ("护理员", "按本次入住记录服务", "区分实际护理时间和录入时间。交班备注只留在院内，照护摘要按授权展示。", [
        ("我负责的长者", "care-1366"), ("手机", "care-390"), ("登记护理", "addCare")]),
    ("院方", "从院务概览追到一次护理", "原院获授权的护理主管可以处理换岗前的异议。即使长者已经退住，也能追查原文和复核结论。", [
        ("院务概览", "admin-1366"), ("退住后复核", "history"), ("核实无误", "versions")]),
    ("登录", "一个入口，五种身份", "登录后按岗位和授权展示不同页面。本页面收录本机实测截图，不会连接系统或提交数据。", [
        ("桌面", "login-1366"), ("手机", "login-390")])
]
assets = {key: "data:image/png;base64," + b64encode((evidence/(key+".png")).read_bytes()).decode()
          for _, _, _, shots in gallery for _, key in shots}
template = """<!doctype html><html lang="zh-CN"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>祥和颐养中心 · 0.2.0 界面实录</title>
<style>
*{box-sizing:border-box}body{margin:0;background:#f6f6ef;color:#163f35;font:16px/1.65 "PingFang SC","Microsoft YaHei",sans-serif}
main{width:min(1360px,92%);margin:auto}header,nav,#views,footer{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
header{justify-content:space-between;padding:24px 0;border-bottom:1px solid #cbdad2}
header b{font:700 22px "Songti SC",serif;letter-spacing:.08em}small,footer{color:#577267;font-size:14px}
.grid{display:grid;grid-template-columns:310px minmax(0,1fr);gap:clamp(20px,4vw,64px);padding:32px 0;align-items:center}
h1{font:800 clamp(30px,3vw,44px)/1.38 "Songti SC",serif;margin:26px 0 12px;letter-spacing:.035em;text-wrap:balance}
p{color:#48655b;margin:0 0 28px}button{cursor:pointer;min-height:42px;font:inherit;color:inherit;border-radius:12px;border:1px solid transparent;background:none;padding:6px 14px}
button:focus-visible{outline:3px solid #26906e}button:hover{background:#e1ebe0}nav button{background:#fff;border-color:#dde6dd}
button[aria-pressed=true]{background:#155746;color:white;border-color:#155746}
#views button{font-size:15px;border-radius:9px;padding:6px 12px}#views button[aria-pressed=true]{background:#d9ebdf;color:#144f3b;border-color:transparent;font-weight:600}
figure{margin:0;min-width:0;display:grid;place-items:center;min-height:clamp(500px,74vh,840px);background:radial-gradient(ellipse at 85% 8%,#f6eed2,transparent 48%),linear-gradient(145deg,#dae9dc,#eaf0e6);border-radius:27px;padding:20px}
img{display:block;max-height:clamp(460px,69vh,800px);max-width:100%;border-radius:14px;box-shadow:0 12px 35px #13392d20;background:white;cursor:zoom-in}
figure.zoom{display:block;overflow:auto;max-height:77vh}figure.zoom img{max-width:none;max-height:none;cursor:zoom-out;margin:auto}
footer{justify-content:space-between;padding:18px 0;border-top:1px solid #cbdad2}
@media(max-width:880px){.grid{grid-template-columns:minmax(0,1fr);padding:16px 0}header{padding:14px 0}nav{gap:5px}button{padding:4px 10px;font-size:15px}h1{font-size:25px;margin:17px 0 4px}p{font-size:15px;margin-bottom:8px}figure{min-height:0;padding:12px}img{max-height:74vh}#views{gap:2px}#views button{padding:4px 8px}}
@media(prefers-reduced-motion:no-preference){button{transition:background-color .17s}img{animation:appear .25s ease-out}@keyframes appear{from{opacity:.6;transform:translateY(4px)}}}
</style></head>
<body><main><header><b>祥和颐养中心</b><small>第二小组　·　0.2.0　界面实录</small></header>
<div class="grid"><section><nav aria-label="角色"></nav><h1 id="title"></h1><p id="note"></p><div id="views" aria-label="查看场景" role="group"></div></section>
<figure aria-live="polite"></figure></div>
<footer><span>本机实测截图　·　全部为模拟资料</span><span>点击图片可查看原始尺寸</span></footer></main>
<script>
const data=__DATA__,assets=__ASSETS__
const nav=document.querySelector('nav'),views=document.querySelector('#views'),figure=document.querySelector('figure')
function make(label,fn){const b=document.createElement('button');b.textContent=label;b.onclick=fn;return b}
function press(container,index){[...container.children].forEach((el,i)=>el.setAttribute('aria-pressed',String(i===index)))}
function show(i){
  const [role,title,note,items]=data[i]
  press(nav,i)
  document.querySelector('#title').textContent=title
  document.querySelector('#note').textContent=note
  function select(j){
    press(views,j)
    const img=new Image()
    img.src=assets[items[j][1]]
    img.alt=role+' · '+items[j][0]+'实测截图'
    img.tabIndex=0
    img.setAttribute('role','button')
    img.setAttribute('aria-label',img.alt+'，切换原始大小')
    img.onclick=()=>figure.classList.toggle('zoom')
    img.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();img.click()}}
    figure.classList.remove('zoom')
    figure.replaceChildren(img)
  }
  views.replaceChildren(...items.map(([label],j)=>make(label,()=>select(j))))
  select(0)
}
nav.replaceChildren(...data.map(([label],i)=>make(label,()=>show(i))))
show(0)
</script></body></html>"""
out = root / 'release/祥和颐养中心-0.2.0-界面实录.html'
out.write_text(template.replace('__DATA__',json.dumps(gallery,ensure_ascii=False)).replace('__ASSETS__',json.dumps(assets)),encoding='utf8')
print(out, len(assets), 'captures')
