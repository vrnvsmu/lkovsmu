'use strict'
const $=s=>document.querySelector(s),app=$('#app'),foot=$('footer'),sheet=$('dialog')
const esc=s=>String(s??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('"','&quot;').replaceAll('>','&gt;')
const paths={
 cal:'M5 5h14q2 0 2 2v13H3V7q0-2 2-2M3 10h18M8 3v4m8-4v4M8 14h1m3 0h1m3 0h.1M8 17h1m3 0h1',
 star:'M12 2l3 6.6 7 .9-5.2 5 1.3 7L12 18l-6.1 3.5 1.3-7L2 9.5l7-.9Z',
 user:'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21q0-7 8-7t8 7Z',
 bell:'M4 17q2-2 2-7a6 6 0 0 1 12 0q0 5 2 7ZM10 20q2 2 4 0M12 2v2',
 search:'M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0M15 15l6 6',
 prev:'M15 6l-6 6 6 6',next:'M9 6l6 6-6 6',down:'M6 9l6 6 6-6',up:'M6 15l6-6 6 6',
 close:'M6 6l12 12M6 18L18 6',plus:'M12 4v16M4 12h16',
 edit:'M4 16L17 3l4 4L8 20l-5 1zM14 6l4 4',
 moon:'M10 3a9 9 0 1 0 11 11A8 8 0 0 1 10 3Z',
 sun:'M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 1v2m0 18v2M1 12h2m18 0h2M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2',
 refresh:'M20 5v6h-6M20 11a8 8 0 1 0-1 6',check:'M4 12l5 5L20 6'}
const icon=k=>`<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${paths[k]}"/></svg>`
const btn=(a,t,c='',label='')=>`<button type="button" class="${c}" data-a="${esc(a)}" ${label?'aria-label="'+esc(label)+'"':''}>${t}</button>`
const circle=(a,i,label,on=false)=>btn(a,icon(i),'round '+(on?'on':''),label)
const spinner='<span class="spinner"></span>'
let timer,session=0,s,config,cache,requests,errors
function toast(t){clearTimeout(timer);$('#toast').textContent=t;timer=setTimeout(()=>$('#toast').textContent='',3200)}
function login(msg=''){
 s=null;session++;sheet.close();foot.innerHTML=''
 app.innerHTML=`<section class="login"><div class="brand">${icon('cal')}</div><h1>ЛКО ВГМУ</h1><p>Расписание, оценки и личный кабинет<br>студента ВГМУ им. Н. Н. Бурденко</p>${btn('login','Войти через ВГМУ','primary')}${btn('demo','Посмотреть демоверсию','link')}<small>${esc(msg||'Вход на сайте lko.vrngmu.ru')}</small></section>`
}
function connectionFailed(){login('Вход прерван. Можно повторить попытку.')}
async function connected(){
 const id=++session
 app.innerHTML=spinner
 try{let me=profile(await request('user/profile'));if(id===session){await native('remember');if(id===session)start(me,false)}}
 catch(e){if(id===session)login(e.message)}
}
function demo(){start({name:'Анна Смирнова',group:'П-301',faculty:'Педиатрический факультет',course:3},true)}
function start(me,test){
 session++;cache={};requests={};errors={}
 s={me,test,account:test?'example':'student:'+ (me.number||me.name+' '+me.group),target:{title:me.group,id:me.group},tab:0,day:today(),mode:1,filter:'',q:'',year:academic(),half:0,book:false,term:0}
 config=JSON.parse(localStorage.getItem(s.account)||'{}')
 config={tasks:[],red:[],breaks:true,rating:false,theme:matchMedia('(prefers-color-scheme: dark)').matches?'dark':'light',...config}
 theme();render();scrollTo(0,0)
}
function save(){localStorage.setItem(s.account,JSON.stringify(config))}
function theme(){document.documentElement.dataset.theme=config.theme;native('theme',{value:config.theme})}
const academic=()=>+today().slice(0,4)-(+today().slice(5,7)<9?1:0)
document.addEventListener('click',e=>{
 const a=e.target.closest('[data-a]')?.dataset.a
 if(!a)return
 if(a==='login')return native('login')
 if(a==='demo')return demo()
 if(a==='close')return sheet.close()
 if(s)act(...a.split(':')).catch(err=>toast(err.message))
})
login()
function render(){app.innerHTML='<h1>Расписание</h1>'}

