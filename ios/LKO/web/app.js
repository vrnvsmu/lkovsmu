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
 close:'M6 6l12 12M6 18L18 6',
 edit:'M4 16L17 3l4 4L8 20l-5 1zM14 6l4 4',
 moon:'M10 3a9 9 0 1 0 11 11A8 8 0 0 1 10 3Z',
 sun:'M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 1v2m0 18v2M1 12h2m18 0h2M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2',
 refresh:'M20 5v6h-6M20 11a8 8 0 1 0-1 6',check:'M4 12l5 5L20 6'}
const icon=k=>`<svg aria-hidden="true" viewBox="0 0 24 24"><path d="${paths[k]}"/></svg>`
const btn=(a,t,c='',label='')=>`<button type="button" class="${c}" data-a="${esc(a)}" ${label?'aria-label="'+esc(label)+'"':''}>${t}</button>`
const circle=(a,i,label,on=false)=>btn(a,icon(i),'round '+(on?'on':''),label)
const spinner='<span class="spinner"></span>'
let timer,session=0,s,config,cache,requests,errors
function toast(t){clearTimeout(timer);if(sheet.open){let el=sheet.querySelector('.alert')||sheet.appendChild(document.createElement('p'));el.className='alert';el.textContent=t;return}$('#toast').textContent=t;timer=setTimeout(()=>$('#toast').textContent='',3200)}
let archive=null
function login(msg=''){
 archive=null
 monthSeeds.clear()
 app.className='';s=null;session++;sheet.close();foot.innerHTML=''
 app.innerHTML=`<section class="login"><img class="brand" src="lko_mark.webp" alt="ВГМУ"><h1>Личный кабинет</h1><p>ВГМУ им. Н. Н. Бурденко</p><form id="signin">
 <input required autocomplete="username" autocapitalize="none" autocorrect="off" spellcheck="false" inputmode="email" placeholder="E-mail" aria-label="E-mail" enterkeyhint="next">
 <input required type="password" autocomplete="current-password" placeholder="Пароль" aria-label="Пароль" enterkeyhint="go">
 <label class="remember"><input id="remember" type="checkbox" checked>Запомнить меня</label>
 <button class="primary" type="submit">Войти</button></form>${btn('demo','Посмотреть демоверсию','link')}<label class="archivePick">Открыть архив HAR<input type="file" id="archiveFile" hidden></label><small role="status">${esc(msg)}</small></section>`
 const form=document.querySelector('#signin')
 form.onsubmit=async e=>{
  e.preventDefault()
  const [user,secret,remember,submit]=form.elements
  const note=app.querySelector('[role=status]')
  if(submit.disabled)return
  if(!user.value.trim()){user.focus();return}
  document.activeElement.blur()
  const controls=app.querySelectorAll('input,button')
  controls.forEach(c=>c.disabled=true)
  submit.textContent='Входим…'
  note.textContent=''
  try{
   const pending=native('login',{login:user.value.trim(),password:secret.value,remember:remember.checked})
   secret.value=''
   const error=await pending
   if(!error)return
   note.textContent=error
  }catch{note.textContent='Не удалось выполнить вход. Повторите попытку.'}
  controls.forEach(c=>c.disabled=false)
  submit.textContent='Войти'
 }
}
function connectionFailed(){login('Вход прерван. Можно повторить попытку.')}
const opening=()=>'<section class="login"><img class="crest" src="lko_crest.webp" alt="Герб ВГМУ"><h3>Открываем кабинет</h3><progress></progress></section>'
function showOpening(){app.innerHTML=opening()}
function restoreFailed(message){
 app.innerHTML='<section class="login"><h2>Вход в кабинет</h2><p>'+esc(message)+'</p>'+btn('retryAccount','Повторить','primary')+btn('forgetAccount','Забыть аккаунт','link')+'</section>'
}
async function connected(){
 const id=++session
 app.className='';app.innerHTML=opening()
 try{let me=profile(await request('user/profile'));if(!me.group){
   try{const groups=dashboard(await request('dashboard')).groups;if(groups.length===1)me.group=groups[0]}catch{}
  }
  if(id===session)start(me,false)}
 catch(e){if(id===session)login(e.message)}
}
function demo(){start({name:'Анна Смирнова',group:'П-301',faculty:'Педиатрический факультет',course:3},true)}
function start(me,test){
 monthSeeds.clear();session++;cache={};requests={};errors={}
 s={me,test,account:test?'example':'student:'+ (me.number||me.name+' '+me.group),target:{title:me.group,id:me.group},tab:0,day:today(),mode:1,filter:'',q:'',year:academic(),half:0,book:false,term:0}
 config=JSON.parse(localStorage.getItem(s.account)||'{}')
 config={tasks:[],red:[],breaks:true,rating:false,theme:null,...config}
 theme();if(!config.taught)beginTour();render();scrollTo(0,0)
 if(!test){
  if(config.alerts)native('scheduleGrades',{enabled:true})
  syncRed()
  setTimeout(resumeChecks,2500)
  const id=session
  setTimeout(()=>{
   if(!s||session!==id||s.tab!==0||!s.target.id)return
   for(const offset of [1,-1]){
    const m=addMonth(month(s.day),offset)
    loadData('s'+m,active=>schedule(s.target,m,active))
   }
  },800)
 }
}
// Retain edits until the device calendar accepts them. Never merge across logins.
let redJob=null
async function syncRed(){
 if(!s||s.test||!s.me.number||!config.redCalendar||document.hidden)return
 const owner=config,calendar=owner.redCalendar.id,year=Number(s.day.slice(0,4))
 if(redJob?.owner===owner){redJob.again=true;return}
 const job=redJob={owner},changes={...owner.redChanges}
 try{
  const dates=await native('syncDates',{calendar,year,number:s.me.number,changes})
  if(owner!==config||!s||owner.redCalendar?.id!==calendar)return
  for(const [d,on] of Object.entries(changes))if(owner.redChanges[d]===on)delete owner.redChanges[d]
  const next=new Set([...owner.red.filter(d=>!d.startsWith(year+'-')),...dates])
  for(const [d,on] of Object.entries(owner.redChanges||{}))on?next.add(d):next.delete(d)
  const changed=next.size!==owner.red.length||owner.red.some(d=>!next.has(d))
  owner.red=[...next];save()
  if(changed&&s.tab===0&&!point&&!slider)render()
 }catch{
  if(owner===config&&s&&owner.redCalendar)toast('Красные даты сохранены локально. Проверьте календарь в профиле.')
 }finally{
  if(redJob===job){redJob=null;if(job.again)syncRed()}
 }
}
document.addEventListener('visibilitychange',syncRed)
setInterval(()=>{if(s?.tab===0&&s.mode===30)syncRed()},60000)

function save(){localStorage.setItem(s.account,JSON.stringify(config))}
function theme(){
 const system=matchMedia('(prefers-color-scheme: dark)').matches?'dark':'light'
 document.documentElement.dataset.theme=config.theme||system
 native('theme',{value:config.theme||'system'})
}
matchMedia('(prefers-color-scheme: dark)').addEventListener('change',()=>{if(s&&!config.theme){theme();render()}})
const academic=()=>+today().slice(0,4)-(+today().slice(5,7)<9?1:0)
document.addEventListener('click',e=>{
 const a=e.target.closest('[data-a]')?.dataset.a
 if(!a)return
 if(a==='retryAccount')return native('retryAccount')
 if(a==='forgetAccount')return native('forgetAccount').then(()=>login())
 if(a==='login')return login()
 if(a==='archiveTab')return showArchive(0)
 if(a.startsWith('archiveTab:'))return showArchive(Number(a.split(':')[1]))
 if(a==='demo')return demo()
 if(a==='close'){
  if(matchMedia('(prefers-reduced-motion: reduce)').matches)return sheet.close()
  const header=sheet.firstChild
  sheet.animate([{transform:'translateY(0)'},{transform:'translateY(100%)'}],{duration:185,easing:'ease-in'}).onfinish=()=>{if(header===sheet.firstChild)sheet.close()}
  return
 }
 if(s)act(...a.split(':')).catch(err=>toast(err.message))
})
login()

const range=n=>Array.from({length:n},(_,i)=>i)
const formatters=new Map()
function dateText(day,options={day:'numeric',month:'long'}){
 const k=JSON.stringify(options)
 if(!formatters.has(k))formatters.set(k,new Intl.DateTimeFormat('ru-RU',{...options,timeZone:'UTC'}))
 return formatters.get(k).format(new Date(day))
}
const capital=t=>t[0].toUpperCase()+t.slice(1)
const days=ym=>range(+shift(addMonth(ym,1)+'-01',-1).slice(-2)).map(i=>ym+'-'+pad(i+1))
const exam=t=>/зач[её]т|экзамен/i.test(t)
const grade=v=>v==='Н'?'<b class="grade absent" aria-label="Отсутствие">Н</b>':`<b class="grade g${Number(v)}">${esc(v)}</b>`
function examBadge(value){
 const v=String(value??'').trim().toLowerCase().replaceAll('ё','е')
 const score=new Map([['отлично',5],['зачтено',5],['зачет',5],['зачетно',5],['зачтен',5],['зачтена',5],
  ['хорошо',4],['удовлетворительно',3],['неудовлетворительно',2],['не зачтено',2],['незачтено',2],
  ['не зачет',2],['незачет',2],['неявка',2]]).get(v)||Number(v)
 return `<span class="badge examScore g${score}">${esc(value||'Без оценки')}</span>`
}
const weekValue=v=>`<span class="weekValue ${v==='Н'?'absent':'score'+Number(v)}">${esc(v)}</span>`
const badge=t=>`<span class="badge ${exam(t)?'red':/лекци/i.test(t)?'purple':''}">${esc(t)}</span>`
const currentTime=()=>new Date(Date.now()+10800000).toISOString().slice(11,16)
const subjects=['Патологическая анатомия','Фармакология','Общая хирургия']
function examples(ym){
 const result=[]
 days(ym).forEach(day=>{
  if(day!==today()&&new Date(day).getUTCDay()===0)return
  subjects.slice(0,day===today()?3:1+(+day.slice(-2)%3)).forEach((title,i)=>result.push({
   title,day,start:['08:30','10:20','13:00'][i],end:['10:05','11:55','14:35'][i],room:['Ауд. 205','Лекционный зал','Корпус 2, ауд. 14'][i],
   teacher:['Екатерина Александровна Иванова','Иван Викторович Петров','Елена Андреевна Смирнова'][i],
   type:['Практика','Зачёт','Экзамен'][i],marks:[[10,8],['Н'],[8,4,5,10]][i].map((value,j)=>({value,topic:[['Нарушения кровообращения','Воспаление'],['Общая фармакология'],['Асептика','Антисептика','Гемостаз','Перевязки']][i][j]})),rating:[92,88,96][i]}))
 })
 return result
}
let queue=[],running=0
function trimQueue(){
 // Keep the selected week and the week currently in the date strip.
 // Running calls may finish and populate the cache; skip obsolete queued ones.
 queue=queue.filter(job=>{
  if(job.id!==session)return false
  if(!/^[jsw]\d/.test(job.k)||s.wanted.has(job.k)||s.tour&&job.k.startsWith('s'))return true
  delete requests[job.k]
  return false
 })
}
function pump(){
 while(queue.length&&running<2){
  const wanted=queue.findIndex(job=>job.id===session&&s?.wanted?.has(job.k))
  const job=queue.splice(wanted<0?0:wanted,1)[0]
  if(job.id!==session)continue
  running++;job.run().finally(()=>{running--;pump()})
 }
}
function loadData(k,fn){
 if(cache[k]||requests[k]||errors[k])return
 const id=session,token=requests[k]={}
 const active=()=>session===id&&requests[k]===token
 queue[k==='b'||k==='feed'?'unshift':'push']({id,k,async run(){
  if(!active())return
  try{
   let result
   try{result=await fn(active)}catch(err){
    if(!k.startsWith('j')||!active())throw err
    await new Promise(r=>setTimeout(r,900));result=await fn(active)
   }
   if(active()){
    cache[k]=result
    if(k.startsWith('w')){
     const weeks=Object.keys(cache).filter(x=>x.startsWith('w'))
     const old=weeks.find(x=>x!==k&&!s.wanted.has(x))
     if(weeks.length>8&&old)delete cache[old]
    }
    if(k.startsWith('s')){
     const pages=Object.keys(cache).filter(x=>/^s\d/.test(x))
     const expired=pages.find(x=>x!==k&&!s.wanted?.has(x))
     if(pages.length>10&&expired)delete cache[expired]
    }
   }
  }catch(err){if(active())errors[k]=err.message||'Нет связи с ЛКО'}
  if(active()){delete requests[k];if(!document.activeElement?.matches('#query,.inlineSearch input'))schedulePaint(k)
   else document.activeElement.addEventListener('blur',()=>setTimeout(()=>{if(s&&id===session)schedulePaint(k)},160),{once:true})}
 }})
 pump()
}
function marksFor(ym){
 const k='j'+ym
 if(s.test)cache[k]??=examples(ym).filter(e=>e.day<=today())
 else loadData(k,()=>journal(ym))
 return cache[k]||[]
}
function lessons(ym,visible){
 const k='s'+ym
 if(s.test)cache[k]??=examples(ym)
 else loadData(k,active=>schedule(s.target,ym,active))
 const own=s.target.id===s.me.group&&!s.target.teacher
 const rows=own?marksFor(ym):[]
 const page=(cache[k]||[]).filter(e=>!visible||visible.has(e.day))
 const index=new Map()
 for(const row of rows)if(!visible||visible.has(row.day))index.set(row.day+key(row.title),row)
 return [...page.map(e=>{
  let row=index.get(e.day+key(e.title))
  if(row?.marks.some(m=>m.value==='Н')){
   const same=page.filter(t=>t.day===e.day&&key(t.title)===key(e.title))
   if(same.length>1&&same.length===row.eventCount){
    const marks=row.marks.filter(m=>m.index===same.indexOf(e))
    row=marks.length?{...row,marks}:null
   }
  }
  return {...e,row}
 }),...config.tasks.filter(t=>month(t.day)===ym)].sort((a,b)=>(a.day+a.start).localeCompare(b.day+b.start))
}
function dataStatus(keys){
 const err=keys.find(k=>errors[k])
 return err?btn('refresh',esc(errors[err])+' · Повторить','notice'):keys.some(k=>requests[k])?spinner:''
}
const segment=(list,val,action)=>`<div class="seg">${list.map(([id,text,label])=>btn(action+':'+id,text,id===val?'on':'',label)).join('')}</div>`
const themes=()=>segment([['light',icon('sun'),'Светлая тема'],['dark',icon('moon'),'Тёмная тема']],document.documentElement.dataset.theme,'theme')
const arrows=()=>`<div class="row">${circle('move:-1','prev','Назад')}${circle('move:1','next','Вперёд')}</div>`
const controls=()=>`<div class="row">${circle('search','search','Поиск',s.search)}${circle('notices','bell','Уведомления')}</div>`
function matchesLesson(e){
 return (!s.filter||s.filter===e.type)&&(!s.q||key([e.title,e.teacher,e.room,e.note].join(' ')).includes(key(s.q)))
}
function calendar(dates,list,full){
 const missed=new Set()
 if(s.target&&!s.target.teacher&&s.target.id===s.me.group){
  for(const ym of new Set(dates.map(month))){
   for(const row of cache['j'+ym]||[])if(row.marks.some(m=>m.value==='Н'))missed.add(row.day)
  }
 }
 const offset=full?(new Date(dates[0]).getUTCDay()+6)%7:0
 return `<section class="calendar ${full?'full':''}"><div class="grid">${['Пн','Вт','Ср','Чт','Пт','Сб','Вс'].map((t,i)=>'<small class="'+(i===(new Date(s.day).getUTCDay()+6)%7?'bold':'')+'">'+t+'</small>').join('')}${'<i></i>'.repeat(offset)}${dates.map(day=>{
  const events=list.filter(e=>e.day===day),count=events.filter(e=>!e.personal&&matchesLesson(e)).length
  const absent=missed.has(day)||events.some(e=>e.row?.marks?.some(m=>m.value==='Н'))
  return btn('day:'+day,`<span style="--angle:${Math.min(count,4)*90}deg">${+day.slice(-2)}${count?`<sup class="${events.some(e=>exam(e.type))?'alert':''}">${count}</sup>`:''}${absent?'<i class="absenceLine"></i>':events.some(e=>e.row)?'<i></i>':''}</span>`,
  ['date',day===s.day&&!s.whole?'selected':'',config.red.includes(day)?'marked':'',count?'busy':''].join(' '),dateText(day)+(absent?', пропуск':''))
 }).join('')}</div></section>`
}
const minutes=t=>Number(t.slice(0,2))*60+Number(t.slice(3,5))
const duration=n=>[n>=60?Math.floor(n/60)+' ч':'',n%60?n%60+' мин':''].join(' ').trim()
function card(e){
 const active=e.day===today()&&e.start<=currentTime()&&currentTime()<e.end
 const id=s.entries.push(e)-1
 const all=e.row?.marks||[],marks=all.slice(0,4)
 if(all.length>4&&!marks.some(m=>m.value==='Н')&&all.some(m=>m.value==='Н'))marks[3]=all.find(m=>m.value==='Н')
 return `<article class="card ${active?'live':''}"><aside>${active?'<small>Сейчас</small>':''}<div class="time">${esc(e.start)}<small>${esc(e.end)}</small></div>${circle('alarm:'+id,'bell','Добавить в календарь')}</aside>
 ${btn('lesson:'+id,`<div class="info"><strong>${esc(e.title)}</strong><div class="meta">${badge(/^практическое занятие$/i.test(e.type)?'Практика':e.type)}<small>${esc(e.room)}</small></div><small>${esc(e.teacher||e.note)}</small></div>${marks.length?`<div class="marks n${marks.length}">${marks.map(m=>grade(m.value)).join('')}</div>`:''}`,'open')}</article>`
}
function timetable(){
 teachingWeek()
 const full=s.mode===30,ym=month(s.day)
 const dates=full?days(ym):range(7).map(i=>shift(monday(s.day),i))
 const months=[...new Set(dates.map(month))]
 const keys=months.flatMap(m=>['s'+m,'j'+m])
 s.wanted=new Set(keys)
 const visible=new Set(dates)
 const list=months.flatMap(m=>lessons(m,visible)).filter(e=>visible.has(e.day))
 let title=s.mode===7?'Неделя':full?capital(dateText(s.day,{month:'long'}))+' <em>'+ym.slice(0,4)+'</em>':s.day===today()?'Сегодня':dateText(s.day)
 const types=[...new Set(list.map(e=>e.type).filter(Boolean))]
 if(s.filter&&!types.includes(s.filter))types.unshift(s.filter)
 const search=s.search?`<div class="row find"><input id="query" placeholder="Поиск по расписанию" value="${esc(s.q)}">${circle('target','user','Группа или преподаватель')}${circle('refresh','refresh','Обновить')}</div><div class="chips">${['',...types].map(t=>btn('filter:'+types.indexOf(t),esc(t||'Все'),s.filter===t?'on':'')).join('')}</div>`:''
 s.types=types
 const shown=list.filter(e=>(s.mode===7||s.whole||e.day===s.day)&&matchesLesson(e))
 const dayCounts=new Map()
 for(const row of shown)dayCounts.set(row.day,(dayCounts.get(row.day)||0)+1)
 const state=dataStatus(keys)
 const strip=full?calendar(dates,list,true):weekRail(dates,list)
 const bar=`<div class="row bar">${segment([[1,'1д'],[7,'7д'],[30,'30д']],s.mode,'mode')}${full?circle('edit',s.edit?'check':'edit','Отметить дни',s.edit):''}${arrows()}</div>`
 const dock=`<div class="dock">${full?'':strip}${bar}</div>`
 return `<section class="tools ${config.bottom?'lower':''}"><header>${btn('foldMonth','<span>'+title+'</span>'+icon(full?'up':'down'),'title')}${themes()}${controls()}</header>
 ${s.edit?'<p class="alert">Выберите даты для красной отметки</p>':''}
 ${search}${full?strip:''}
 ${config.bottom?'':dock}
 <div class="row spread">${s.mode===7?'<small>'+dateText(dates[0],{day:'numeric',month:'short'})+' — '+dateText(dates[6],{day:'numeric',month:'short'})+'</small>':''}${full?btn('whole','Весь месяц','link'):''}${s.target.id!==s.me.group?btn('target',esc(s.target.title),'link'):''}${btn('today','Сегодня','link')}</div>
 ${state}${config.bottom?dock:''}</section><section class="lessons ${s.mode===30&&!s.whole?'single':''}"><h2 class="wideTitle">${s.whole?"Занятия за месяц":s.mode===7?"Занятия за неделю":capital(dateText(s.day,{weekday:"long",day:"numeric",month:"long"}))}</h2>${shown.map((e,i)=>{
 const prev=shown[i-1],newDay=prev?.day!==e.day
 const count=newDay?dayCounts.get(e.day):0
 const gap=newDay?0:minutes(e.start)-minutes(prev.end)
 return (newDay&&s.mode!==1?'<h3>'+capital(dateText(e.day,{weekday:'long',day:'numeric',month:'short'}))+'<small>'+count+' '+(count===1?'пара':count<5?'пары':'пар')+'</small></h3>':gap>0&&config.breaks&&!s.filter&&!s.q?'<div class="gap">Перерыв · '+duration(gap)+'</div>':'')+card(e)
 }).join('')||(!state?'<p>Занятий нет</p>':'')}</section>`
}

const yearLabel=y=>y+'/'+String(y+1).slice(-2)
const select=(id,options,value)=>`<select aria-label="${id==='year'?'Год':'Семестр'}" id="${id}">${options.map(([v,t])=>`<option value="${v}" ${value===v?'selected':''}>${t}</option>`).join('')}</select>`
const head=t=>`<header><h2>${t}</h2>${themes()}${circle('notices','bell','Уведомления')}</header>`
function weeklyGrades(){
 const anchor=s.weekDate||today(),start=monday(anchor),days=range(7).map(i=>shift(start,i))
 const k='w'+start
 s.wanted=new Set([k])
 if(s.test){
  const events=[...new Set(days.map(month))].flatMap(examples).filter(e=>days.includes(e.day)&&e.day<=today())
  cache[k]=subjects.map(title=>({title,summary:'Рейтинг 84 · Средний балл 4,5 · Пропуски 0-1',cells:new Map(events.filter(e=>e.title===title).map(e=>[e.day,e]))}))
  const title='Клиническая лабораторная диагностика'
  cache[k].push({title,cells:new Map([[start,{title,day:start,marks:[],type:'Лекция'}]])})
 }else loadData(k,()=>journalWeek(start))
 const label=(d,year)=>dateText(d,{day:'numeric',month:'short',year:year?'numeric':undefined})
 const toolbar=`<div class="weekActions row">
  <div class="row weekPicker">${circle('weekStep:-1','prev','Предыдущая неделя')}
  <label class="weekRange">${label(start,start.slice(0,4)!==days[6].slice(0,4))} – ${label(days[6],true)}${icon('down')}
   <input type="date" id="weekPick" value="${anchor}" aria-label="Выбрать дату"></label>
  ${circle('weekStep:1','next','Следующая неделя')}</div>
  ${btn('weekStep:0','Сегодня','link')}<button class="link" data-a="weekStats" aria-pressed="${!!s.weekStats}">Сводка</button>${circle('gradeSearch','search','Поиск по предметам',s.gradeSearch)}${circle('refresh','refresh','Обновить неделю')}
 </div>`+(s.gradeSearch?searchBox('subjects','Поиск по предметам'):'')
 const rows=cache[k]||[]
 if(!rows.length)return toolbar+(dataStatus([k])||'<p>На этой неделе занятий нет</p>')
 const now=today()
 const focus=days.includes(s.weekFocus)?s.weekFocus:null
 const header=days.map(d=>{
  const missed=rows.some(r=>r.cells.get(d)?.marks.some(m=>m.value==='Н'))
  return `<th scope="col"><button data-a="weekDay:${d}" aria-pressed="${focus===d}" aria-label="${esc(label(d,true))}${missed?', пропуск':''}">
   <small>${capital(dateText(d,{weekday:'short'}))}</small><span class="${missed?'weekMiss':d===now?'currentDay':''}">${Number(d.slice(-2))}</span></button></th>`
 }).join('')
 if(focus){
  const list=rows.flatMap(({title,cells,summary})=>{
   const r=cells.get(focus)
   if(!r)return []
   const marks=r.marks.map(m=>weekValue(m.value)).join('  ')||'Без оценки'
   return [`<button data-match="${esc(title)}" data-a="weekCell:${s.entries.push(r)-1}"><strong>${esc(title)}</strong>
    <small>${marks}</small>${s.weekStats?'<small>'+esc(summary||'Сводка недоступна')+'</small>':''}</button>`]
  }).join('')
  return toolbar+`<div class="weekTable"><table><thead><tr><th>Дисциплина</th>${header}</tr></thead></table>
   <div class="weekList">${btn('weekDay:'+focus,esc(label(focus,true))+' · Вся неделя')}${list||'<p>На этот день занятий нет</p>'}</div></div>`
 }
 const body=rows.map(({title,cells,summary})=>{
  const columns=days.map(d=>{
   const r=cells.get(d)
   if(!r)return '<td></td>'
   const values=r.marks.map(m=>String(m.value)),missing=values.includes('Н')
   const text=values.map(weekValue).join('')
   const aria=title+', '+label(d,true)+', '+(values.map(v=>v==='Н'?'пропуск':v).join(', ')||'без оценки')
   return `<td class="hasLesson ${missing?'missed':''}">${btn('weekCell:'+(s.entries.push(r)-1),text,'weekMarks'+(values.length?'':' ungraded'),aria)}</td>`
  }).join('')
  return `<tr data-match="${esc(title)}"><th scope="row">${esc(title)}${s.weekStats?'<small>'+esc(summary||'Сводка недоступна')+'</small>':''}</th>${columns}</tr>`
 }).join('')
 return toolbar+`<div class="weekTable"><table aria-label="Успеваемость за неделю"><thead><tr><th scope="col">Дисциплина</th>${header}</tr></thead><tbody>${body}</tbody></table></div>`
}
function grades(){
 const years=range(Math.min(10,s.me.course||6)).map(i=>academic()-i)
 let top=head('Успеваемость')+segment([[0,'Журнал'],[1,'Зачётка']],+s.book,'book')
 if(s.book){
  if(s.test)cache.b=subjects.map((title,i)=>({title,term:5,type:i?'Экзамен':'Зачёт',value:i?'Отлично':'Зачтено',date:'18.12.'+academic(),teacher:'Иванова Е. А.',hours:144,credits:4}))
  else loadData('b',async()=>bookRows(await request('student/book/list')))
  const all=cache.b||[],terms=[...new Set(all.map(r=>r.term))].sort((a,b)=>b-a)
  const term=terms.includes(s.term)?s.term:0
  return top+'<div class="termBar"><div class="chips">'+[0,...terms].map(t=>btn('term:'+t,t?t+' семестр':'Все',term===t?'on':'')).join('')+'</div>'+circle('refresh','refresh','Обновить')+'</div>'+dataStatus(['b'])+
   (terms.filter(t=>!term||t===term).map(t=>'<h3>'+t+' семестр · '+Math.ceil(t/2)+' курс</h3>'+all.filter(e=>e.term===t).map(e=>btn('exam:'+(s.entries.push(e)-1),`<strong>${esc(e.title)}</strong><p>${esc(e.type)} · ${esc(e.date)}</p>${examBadge(e.value)}`,'panel exam')).join('')).join('')||(!dataStatus(['b'])?'<p>Записей пока нет</p>':''))
 }
 top+=segment([[0,'По предметам'],[1,'За неделю']],Number(!!s.weekly),'journalView')
 if(s.weekly)return top+weeklyGrades()
 const firstTerm=Math.max(1,2*(years.length-1-years.indexOf(s.year))+1)
 const months=(s.all?years:[s.year]).flatMap(y=>range(12).reverse().filter(i=>!s.half||s.half===(i<5?1:2)).map(i=>addMonth(y+'-09',i))).filter(m=>m<=month(today()))
 s.wanted=new Set(months.map(m=>'j'+m))
 const rows=months.flatMap(marksFor).flatMap(row=>{
  if(!row.resolved)return [row]
  const times=[...new Set(row.marks.map(m=>m.start))]
  if(times.length<2||times.some(t=>!t))return [row]
  return times.map(slot=>({...row,slot,marks:row.marks.filter(m=>m.start===slot)}))
 }).sort((a,b)=>b.day.localeCompare(a.day))
 const map=new Map()
 for(const r of rows){
  const m=+r.day.slice(5,7),y=+r.day.slice(0,4)-(m<9?1:0),term=(years[0]-y)
  const sub=config.rating?yearLabel(y)+' · '+((years.length-term-1)*2+(m>=9||m===1?1:2))+' семестр':''
  const k=r.title+sub
  if(!map.has(k))map.set(k,{sub,title:r.title,rows:[]})
  const group=map.get(k)
  group.rows.push(r);group.rating??=r.rating
 }
 const state=dataStatus(months.map(m=>'j'+m))
 return top+`<div class="filters">${select('year',s.all?[[0,'Год'],...years.map(y=>[y,yearLabel(y)])]:years.map(y=>[y,yearLabel(y)]),s.all?0:s.year)}${select('half',[[0,'Семестр'],[1,firstTerm+' семестр'],[2,(firstTerm+1)+' семестр']],s.half)}${btn('years','Все годы',s.all?'on':'')}</div>
 <div class="row summary"><b>Оценки <span class="count">${rows.reduce((n,r)=>n+r.marks.filter(m=>m.value!=='Н').length,0)}</span></b>${'<button data-a="rating" class="ratingToggle" aria-pressed="'+!!config.rating+'"><span>'+icon('check')+'</span>Рейтинг</button>'}${circle('gradeSearch','search','Поиск по предметам',s.gradeSearch)}${circle('refresh','refresh','Обновить')}</div>${s.gradeSearch?searchBox('subjects','Поиск по предметам'):''}${state}
 ${Array.from(map.values()).map((g,i)=>{
  const marks=[]
  let total=0
  for(let n=g.rows.length-1;n>=0;n--){
   const list=g.rows[n].marks
   total+=list.length
   for(let p=list.length-1;p>=0&&marks.length<6;p--)marks.push(list[p])
  }
  const opened=s.openSubject===g.title+g.sub
  const lines=!opened?'':g.rows.map(r=>btn('result:'+(s.entries.push(r)-1),`<span>${esc(r.day.split('-').reverse().join('.')+(r.slot?' · '+r.slot:''))}</span>${r.marks.map(m=>grade(m.value)).join('')}`,'result')).join('')
  ;(s.groups??=[])[i]=g.title+g.sub
  return `<section class="panel subject" data-match="${esc(g.title)}">${btn('subject:'+i,'<strong>'+esc(g.title)+'</strong>'+(config.rating?grade(g.rating??'—'):'')+icon(opened?'up':'down'),'subjectTitle')}<small>${esc(g.sub)}</small>
   ${opened?lines:'<div class="previewMarks">'+marks.slice(0,6).map(m=>grade(m.value)).join('')+(total>6?'<b>+'+(total-6)+'</b>':'')+'</div>'}</section>`
 }).join('')||(!state?'<p>Нет оценок за этот период</p>':'')}`
}
const setting=(a,t,enabled)=>btn(a,esc(t)+`<i class="toggle ${enabled?'yes':''}"></i>`,'setting')
function gradeOptions(){
 if(s.test)return ''
 const status=s.checkStatus||(config.lastCheck?new Date(config.lastCheck).toLocaleString('ru-RU'):'')
 return '<section class="panel">'+setting('gradeAlerts','Уведомления об оценках',config.alerts)+'<small>Проверка при открытии и каждые 15 минут в приложении. Время фонового обновления определяет iOS.</small>'+(config.alerts?btn('checkGrades',s.checking?'Проверяем…':'Проверить сейчас','link')+'<small>'+esc(status)+'</small>':'')+'</section>'
}
async function checkGrades(){
 if(!s||s.test||!config.alerts||s.checking)return
 const owner=s,id=session
 s.checking=true
 const current=month(today()),prev=addMonth(current,-1)
 try{
  const [a,b,book]=await Promise.all([journal(current),journal(prev),request('student/book/list').then(bookRows)])
  if(s!==owner||!config.alerts||id!==session)return
  const next={}
  for(const r of [...a,...b]){
   const k=r.day+' · '+r.title
   next[k]=[next[k],...r.marks.map(m=>m.value)].filter(Boolean).join(', ')
  }
  for(const r of book)next[r.term+' семестр · '+r.title+' · '+r.type]=r.value
  const changes=config.snapshot?Object.keys(next).filter(k=>next[k]&&config.snapshot[k]!==next[k]).map(k=>k+' — '+next[k]):[]
  config.snapshot=next
  config.history=changes.concat(config.history||[]).slice(0,40)
  config.lastCheck=Date.now()
  s.checkStatus=''
  cache['j'+current]=a;cache['j'+prev]=b;cache.b=book
  save()
  if(changes.length){await native('gradeChange');toast('Обновлены оценки')}
  return true
 }catch{owner.checkStatus='Не удалось проверить оценки'}
 finally{owner.checking=false;if(owner===s&&s.tab!==0)schedulePaint('grades')}
}
function resumeChecks(){
 if(s&&!document.hidden&&config.alerts&&Date.now()-(config.lastCheck||0)>900000)checkGrades()
}
document.addEventListener('visibilitychange',resumeChecks)
setInterval(resumeChecks,900000)
async function notices(){
 const id=session
 modal('Уведомления',spinner)
 const view=sheet.firstElementChild
 let body
 try{
  const list=s.test?[]:dashboard(await request('dashboard')).notices
  body=list===null?'<p>Раздел уведомлений недоступен</p>':list.map(t=>'<p class="field">'+esc(t)+'</p>').join('')||'<p>Нет уведомлений</p>'
 }catch(err){body='<p>'+esc(err.message)+'</p>'}
 if(id===session&&sheet.open&&view.isConnected)modal('Уведомления',(config.history||[]).map(t=>field('Оценки',t)).join('')+body+btn('notices','Обновить','link'))
}
async function accountPage(kind,v){
 const id=session,title=kind==='orders'?'Приказы':kind==='services'?'Услуги':cache.feed.news[+v].title
 modal(title,spinner)
 const view=sheet.firstElementChild
 let body=''
 try{
  if(!s.test){
   const path=kind==='orders'?'student/orders':kind==='services'?'services/my/requests':'news/show/'+cache.feed.news[+v].id
   const doc=parse(await request(path))
   if(kind==='orders')body=all(doc,'tbody tr').map(row=>Array.from(row.cells,c=>c.textContent.trim())).filter(c=>c.length>=3).map(([date,num,t,desc])=>field([date,num].join(' · '),[t,desc].filter(Boolean).join(' — '))).join('')
   else if(kind==='services')body=all(doc,'.py-5.border-b[x-data]').map(el=>{
    const name=txt(el,'.cursor-pointer .font-semibold')
    const dept=all(el,'div').find(x=>x.firstChild?.textContent?.trim().startsWith('Отв. подразделение'))?.textContent||'Услуги ВГМУ'
    return '<div data-match="'+esc(name+' '+dept)+'">'+field(dept,name)+'</div>'
   }).join('')
   else body=all(doc,'article p,main p,.prose p,.ck-content p').map(p=>p.textContent.trim()).filter(t=>t&&t!==title).map(t=>'<p>'+esc(t)+'</p>').join('')
  }
 }catch(err){body='<p>'+esc(err.message)+'</p>'}
 if(id!==session||!sheet.open||!view.isConnected)return
 if(kind==='news'&&cache.feed.news[+v].image)body='<img class="newsImage" alt="" data-pic="'+Number(v)+'">'+body
 if(kind==='services'&&body){s.serviceQuery='';body=btn('site:services/my/requests','Подать заявление','primary')+searchBox('serviceQuery','Найти услугу')+body}
 modal(title,(body||'<p>Нет доступных записей</p>')+(s.test?'':btn('external:'+kind+','+v,'Открыть на сайте ВГМУ','link')))
 loadImages(sheet)
}
function searchBox(id,label){
 return '<label class="inlineSearch">'+icon('search')+'<input type="search" id="'+id+'" placeholder="'+label+'" aria-label="'+label+'" value="'+esc(s[id]||'')+'"></label><p class="emptyFilter" hidden>Ничего не найдено</p>'
}
function filterList(input){
 const root=input.closest('dialog,main'),q=key(input.value)
 const items=all(root,'[data-match]')
 for(const el of items)el.hidden=!key(el.dataset.match).includes(q)
 root.querySelector('.emptyFilter').hidden=!q||items.some(el=>!el.hidden)
}
const avatar=name=>'<span class="avatar">'+esc(name.trim().split(/ +/).slice(0,2).map(p=>p[0]).join('').toUpperCase())+'</span>'
const imageJobs=[]
let decoding=0
function nextPicture(){
 while(decoding<3&&imageJobs.length){
  const job=imageJobs.shift()
  if(!job.target.isConnected||job.id!==session)continue
  decoding++
  job.run().finally(()=>{decoding--;nextPicture()})
 }
}
const images=new IntersectionObserver(entries=>{
 for(const {target,isIntersecting} of entries){
  if(!isIntersecting)continue
  images.unobserve(target)
  const portrait=target.hasAttribute('data-portrait')
  const item=cache.feed?.[portrait?'photos':'news']?.[+target.dataset.pic]
  if(!item?.image)continue
  imageJobs.push({target,id:session,async run(){
   item.picture??=native('newsImage',{path:item.image,portrait}).catch(()=>'')
   const src=await item.picture
   if(!target.isConnected)return
   if(src){target.src=src;target.classList.add('loaded')}
   else{target.remove();item.picture=null}
  }})
  nextPicture()
 }
},{rootMargin:'100px'})
function loadImages(root){for(const img of all(root,'img[data-pic]'))images.observe(img)}
function portrait(name,i){
 const url=cache.feed?.photos?.[i]
 return url?'<span class="avatar portrait">'+avatar(name)+'<img alt="" data-portrait data-pic="'+i+'"></span>':avatar(name)
}
function cabinet(){
 const me=s.me
 if(s.profileOpen)return `<header>${circle('me','prev','Назад')}<h2>Профиль</h2>${themes()}</header><section class="panel identity">${avatar(me.name)}<h3>${esc(me.name)}</h3>${field('Факультет',me.faculty)}${field('Группа',me.group)}${field('Курс',me.course)}${field('Личный номер',me.number)}${s.test?'':btn('site:user/profile','Открыть на сайте ВГМУ','link')}</section><section class="preferences">${gradeOptions()}<h3>Расписание</h3><section class="panel"><h3>Управление расписанием</h3>${layoutPicker()}${btn('tour','Как пользоваться приложением','setting')}${!s.test&&me.number?setting('redSync','Синхронизация красных дат',!!config.redCalendar)+'<small>'+esc(config.redCalendar?.name||'На обоих устройствах выберите один личный облачный календарь. Отметки будут видны в нём как события на весь день.')+'</small>':''}${setting('breaks','Показывать перерывы',config.breaks)}${btn('target','Группа или преподаватель'+icon('next'),'setting')}</section>
 ${btn('logout',s.test?'Выйти из демоверсии':'Выйти из аккаунта','primary')}<p>ЛКО ВГМУ · iOS 2.8.8</p></section>`
 if(s.test)cache.feed={news:[],mates:[me.name]}
 else loadData('feed',async()=>dashboard(await request('dashboard')))
 const feed=cache.feed
 const list=!feed?dataStatus(['feed']):s.mates?(feed.mates.length?searchBox('people','Поиск по имени')+feed.mates.map((name,i)=>`<button class="panel story" data-match="${esc(name)}" data-a="mate:${i}">${portrait(name,i)}<span>${esc(name)}<small>${esc(me.group)}</small></span>${icon('next')}</button>`).join(''):'<p>Список группы недоступен</p>'):feed.news.map((item,i)=>btn('news:'+i,(item.image?'<img alt="" data-pic="'+i+'">':'')+'<span>'+esc(item.title)+'<small>'+esc(item.date)+'</small></span>'+icon('next'),'panel story')).join('')||'<p>Новостей пока нет</p>'
 return head('Личный кабинет')+`<button class="panel story" data-a="me">${avatar(me.name)}<span><strong>${esc(me.name)}</strong><small>${esc([me.group,me.course?me.course+' курс':'',s.test?'Демоверсия':''].filter(Boolean).join(' · '))}</small></span>${icon('next')}</button>
 <section class="services"><div class="quick">${btn('services',icon('edit')+'Услуги','panel')}${btn('orders',icon('cal')+'Приказы','panel')}</div>
 ${segment([[0,'Новости'],[1,'Моя группа']],+!!s.mates,'feed')}${list}
 </section>`
}
const layoutPicker=()=>segment([[0,'Вверху'],[1,'Внизу']],Number(!!config.bottom),'layout')
const tips=[
 ['Где удобнее листать?', 'Дни, режимы и стрелки можно переместить вниз. Изменить выбор можно в профиле.', '.bar>.seg'],
 ['Как читать неделю', 'Число в углу показывает количество пар. Каждая пара заполняет четверть кольца. Черта под датой означает запись в журнале. Красная цифра отмечает зачёт или экзамен, а «Н» в карточке — пропуск.', '.calendar'],
 ['Важные даты', 'Нажмите карандаш, выберите даты и подтвердите галочкой. Чтобы снять выделение, коснитесь даты ещё раз.', '[data-a=edit]'],
 ['Заметка к паре', 'Нажмите колокольчик под временем занятия. Добавьте заметку и сохраните событие в календаре устройства.', 'aside .round'],
 ['Поиск и оценки', 'Лупа открывает фильтры и поиск других групп и преподавателей. Нажмите звезду внизу, затем строку в журнале, чтобы посмотреть темы.', '[data-a=search]']
]
function beginTour(){
 const {day,mode,whole,q,search,filter,target}=s
 s.tour={step:0,before:{day,mode,whole,q,search,filter,target},origin:day}
 s.tab=0;s.search=false;s.filter='';s.q='';s.edit=false;s.whole=false;s.mode=1
 scrollTo(0,0)
}
// Reuse completed requests. The search stops as soon as the user navigates away.
function teachingWeek(){
 const t=s.tour
 if(!t||t.step>1||t.chosen||s.day!==t.origin||!s.target.id)return
 for(const n of [0,-1,1,-2,2]){
  const ym=addMonth(month(t.origin),n),k='s'+ym
  if(errors[k])continue
  if(s.test)cache[k]??=examples(ym)
  if(!cache[k]){loadData(k,active=>schedule(s.target,ym,active));return}
  const nearest=cache[k].map(e=>e.day).filter(Boolean).sort((a,b)=>Math.abs(Date.parse(a)-Date.parse(t.origin))-Math.abs(Date.parse(b)-Date.parse(t.origin)))[0]
  if(nearest){s.day=nearest;t.chosen=nearest;s.mode=7;return}
 }
}
function tourStep(index){
 const t=s.tour
 if(!t)return
 s.edit=false;s.search=false;s.whole=false
 if(index>=tips.length){
  Object.assign(s,t.before);s.tour=null;config.taught=true;save()
 }else{
  t.step=index;t.fold=false
  s.mode=index===2?30:index<2?7:1
 }
 scrollTo(0,0)
}
function showHint(){
 const {step:i,fold}=s.tour,[title,body,selector]=tips[i]
 app.querySelectorAll(selector).forEach(el=>el.classList.add('pointed'))
 app.insertAdjacentHTML('beforeend',`<section class="hint step${i}">
 ${btn('fold','<small>'+(i+1)+' / 5</small><strong>'+title+'</strong>'+icon(fold?'up':'down'),'fold')}
 ${fold?'':`<p>${body}</p>${i===0?layoutPicker():''}<div class="row">
 ${i<4?btn('tip:5','Пропустить','link'):''}<div class="spacer"></div>
 ${i?circle('tip:'+(i-1),'prev','Предыдущая подсказка'):''}
 ${btn('tip:'+(i+1),i===4?'Готово':'Далее','on')}</div>`}</section>`)
}
// Browsing a week never changes the selected date or the lesson list.
function weekRail(dates,list){
 const start=s.browse||dates[0]
 if(s.browse)for(const d of [start,shift(start,6)]){s.wanted.add('s'+month(d));s.wanted.add('j'+month(d))}
 const pages=[-1,0,1].map(offset=>{
  const span=range(7).map(i=>shift(start,offset*7+i))
  const rows=span[0]===dates[0]?list:[...new Set(span.map(month))].flatMap(m=>{
   if(!offset)return lessons(m,new Set(span))
   return cache['s'+m]||[]
  })
  return calendar(span,rows,false)
 })
 return '<div class="weekRail" data-start="'+start+'">'+pages.join('')+'</div>'
}
let railBusy=false,railTimer,paintTimer,holdUntil=0
function mountRail(){
 const rail=app.querySelector('.weekRail')
 clearTimeout(railTimer);railBusy=false
 if(!rail)return
 const center=()=>{rail.scrollLeft=rail.clientWidth}
 center()
 rail.onscroll=()=>{
  if(!rail.isConnected||!rail.clientWidth)return
  railBusy=true
  clearTimeout(railTimer)
  railTimer=setTimeout(function settle(){
   if(point?.row){railTimer=setTimeout(settle,100);return}
   railBusy=false
   if(!rail.isConnected||!s||!rail.clientWidth)return
   const offset=Math.round(rail.scrollLeft/rail.clientWidth)-1
   if(!offset)return
   s.browse=shift(rail.dataset.start,7*offset)
   const start=monday(s.day),dates=range(7).map(i=>shift(start,i))
   const months=[...new Set(dates.map(month))],visible=new Set(dates)
   s.wanted=new Set(months.flatMap(m=>['s'+m,'j'+m]))
   const list=months.flatMap(m=>lessons(m,visible))
   rail.outerHTML=weekRail(dates,list)
   trimQueue()
   mountRail()
  },110)
 }
}
function schedulePaint(k){
 if(!s)return
 if(/^[jsw]\d/.test(k)&&s.wanted&&!s.wanted.has(k)&&!s.tour)return
 if(k==='feed'?s.tab!==2||s.profileOpen:k==='b'?s.tab!==1||!s.book:k.startsWith('s')?s.tab!==0:k.startsWith('j')&&(s.tab===2||s.book&&s.tab===1))return
 if(paintTimer)return
 const id=session
 function flush(){
  paintTimer=null
  if(!s||id!==session)return
  if(point||slider||railBusy||performance.now()<holdUntil){paintTimer=setTimeout(flush,100);return}
  if(document.activeElement?.matches('input,textarea')){document.activeElement.addEventListener('blur',()=>schedulePaint(k),{once:true});return}
  requestAnimationFrame(()=>{if(s&&session===id){if(point||slider||railBusy)schedulePaint(k);else render()}})
 }
 paintTimer=setTimeout(flush,100)
}
addEventListener('scroll',()=>{holdUntil=performance.now()+140},{passive:true})
addEventListener('resize',()=>{const rail=app.querySelector('.weekRail');if(rail&&!railBusy)rail.scrollLeft=rail.clientWidth})
function render(){
 if(!s)return
 clearTimeout(paintTimer);paintTimer=null
 s.entries=[]
 s.wanted=new Set(s.tab===2&&!s.profileOpen?['feed']:s.tab===1&&s.book?['b']:[])
 app.className=['schedule','grades','profile'][s.tab]
 for(const img of all(app,'img[data-pic]'))images.unobserve(img)
 const previous=app.querySelector('.termBar .chips')?.scrollLeft||0
 const chipOffset=app.querySelector('.tools .chips')?.scrollLeft||0
 const html=[timetable,grades,cabinet][s.tab]()
 const redPeriod=s.tab===0&&s.mode===30?s.day.slice(0,7):null
 if(redPeriod&&redPeriod!==s.redPeriod)queueMicrotask(syncRed)
 s.redPeriod=redPeriod
 // Avoid throwing away every card and its listeners while month responses arrive.
 if(s.tab===1&&app.querySelector('.filters')&&!s.book){
  const next=document.createElement('template')
  next.innerHTML=html
  const children=Array.from(next.content.children)
  for(const [index,node] of children.entries()){
   const old=app.children[index]
   if(!old)app.append(node)
   else if(node.tagName==='SELECT'||node.matches('.filters,.inlineSearch')||!old.isEqualNode(node))old.replaceWith(node)
  }
  while(app.children.length>children.length)app.lastElementChild.remove()
 }else app.innerHTML=html
 trimQueue()
 loadImages(app)
 const strip=app.querySelector('.termBar .chips')
 if(strip)strip.scrollLeft=previous
 const filters=app.querySelector('.tools .chips')
 if(filters){
  filters.scrollLeft=chipOffset
  const active=filters.querySelector('.on')
  if(active&&s.filter)filters.scrollLeft+=active.getBoundingClientRect().left-filters.getBoundingClientRect().left-(filters.clientWidth-active.offsetWidth)/2
 }
 const input=app.querySelector('.inlineSearch input')
 if(input)filterList(input)
 if(!s.tab){
  if(config.bottom)app.classList.add('bottom',s.mode===30?'month':'week')
  if(s.tour)showHint()
 }
 if(!foot.firstElementChild)foot.innerHTML=`<nav>${['Расписание','Успеваемость','Личный кабинет'].map((t,i)=>btn('tab:'+i,icon(['cal','star','user'][i])+('<b>'+t+'</b>'),s.tab===i?'active':'',t)).join('')}</nav>`
 const nav=foot.firstElementChild
 updateNav(nav,s.tab)
 mountRail()
}
// The three anchors come from the visible buttons at touch-down. Moving the
// indicator cannot change those anchors or trigger intermediate page loads.
let slider,tabFade,navFrame=0,navGoal=0,navPosition=0,handledPointer
function drawNav(nav,x){
 navPosition=x
 nav.style.setProperty('--pos',x)
 let before=0
 Array.from(nav.children).forEach((el,i)=>{
  const fraction=Math.max(0,1-Math.abs(x-i))
  el.style.setProperty('--before',before)
  el.style.setProperty('--fraction',fraction)
  before+=fraction
 })
}
function aimNav(nav,index,instant=false){
 navGoal=index
 if(instant||matchMedia('(prefers-reduced-motion: reduce)').matches){
  cancelAnimationFrame(navFrame);navFrame=0;drawNav(nav,index);return
 }
 if(navFrame||index===navPosition)return
 let last=performance.now()
 function frame(time){
  navFrame=0
  if(!nav.isConnected)return
  const gap=navGoal-navPosition
  const dt=Math.max(1,Math.min(time-last,48));last=time
  const next=navGoal-gap*Math.exp(-dt/(slider?.root===nav?28:56))
  if(Math.abs(navGoal-next)<.002)return drawNav(nav,navGoal)
  drawNav(nav,next)
  navFrame=requestAnimationFrame(frame)
 }
 navFrame=requestAnimationFrame(frame)
}
function updateNav(nav,index){
 if(!nav||slider?.root===nav)return
 const initial=nav.dataset.tab==null
 nav.dataset.tab=index
 Array.from(nav.children).forEach((el,i)=>{
  el.classList.toggle('active',i===index)
  el.setAttribute('aria-current',i===index?'page':'false')
 })
 aimNav(nav,index,initial)
}
function positionAt(centers,x){
 if(x<=centers[0])return 0
 for(let i=1;i<centers.length;i++){
  if(x<=centers[i])return i-1+(x-centers[i-1])/(centers[i]-centers[i-1])
 }
 return centers.length-1
}
function cancelSlider(){
 const g=slider
 slider=null
 if(!g||!s)return
 if(g.nav)updateNav(g.root,s.tab)
 else if(g.moved)for(const child of g.root.children)child.classList.toggle('on',child===g.initial)
}
document.addEventListener('pointerdown',e=>{
 handledPointer=null
 if(!e.isPrimary||e.button!==0)return cancelSlider()
 const root=e.target.closest('nav,.seg')
 if(!root||!s)return
 const rects=Array.from(root.children,el=>el.getBoundingClientRect())
 const nav=root.tagName==='NAV'
 // During a transition the icon positions, not the destination widths,
 // define the visible touch regions.
 if(nav)rects.forEach((rect,i)=>{
  const left=rect.left,right=rects[i+1]?.left??root.getBoundingClientRect().right-4
  rects[i]={left,right,width:right-left}
 })
 slider={root,nav,x:e.clientX,y:e.clientY,id:e.pointerId,
  initial:root.querySelector('.on'),centers:rects.map(r=>r.left+r.width/2),
  hit:rects.findIndex(r=>e.clientX>=r.left&&e.clientX<r.right)}
 if(nav&&e.isTrusted)root.setPointerCapture?.(e.pointerId)
 holdUntil=performance.now()+340
})
document.addEventListener('pointermove',e=>{
 const g=slider
 if(!g||g.id!==e.pointerId)return
 const dx=Math.abs(e.clientX-g.x),dy=Math.abs(e.clientY-g.y)
 if(!g.moved){
  if(dy>9&&dy>dx)return cancelSlider()
  if(dx<8)return
  if(!g.root.isConnected)return cancelSlider()
  if(!g.nav&&e.isTrusted)g.root.setPointerCapture?.(e.pointerId)
  g.moved=true
 }
 const x=positionAt(g.centers,e.clientX)
 if(g.nav)aimNav(g.root,x)
 else Array.from(g.root.children).forEach((el,i)=>el.classList.toggle('on',i===Math.round(x)))
})
document.addEventListener('pointercancel',e=>{if(e.pointerId===slider?.id)cancelSlider()})
addEventListener('blur',cancelSlider)
document.addEventListener('pointerup',e=>{
 const g=slider
 if(!g||g.id!==e.pointerId)return
 slider=null
 if(!g.root.isConnected||!s||(!g.nav&&!g.moved))return
 if(!g.moved&&Math.abs(e.clientY-g.y)>22)return
 const index=g.moved?Math.round(positionAt(g.centers,e.clientX)):g.hit
 const action=g.root.children[index]?.dataset.a
 handledPointer=g.root
 if(!action||(g.nav&&g.moved&&index===s.tab)){
  if(g.nav)updateNav(g.root,s.tab)
  return
 }
 act(...action.split(':')).catch(err=>toast(err.message))
})
// Ignore only the generated click of this gesture. Keyboard and VoiceOver
// activation, and every new pointer-down, are independent.
document.addEventListener('click',e=>{
 if(e.detail&&handledPointer?.contains(e.target)){
  handledPointer=null;e.preventDefault();e.stopImmediatePropagation()
 }
},true)
function modal(title,body){
 sheet.innerHTML=`<header><h2>${esc(title)}</h2>${circle('close','close','Закрыть')}</header>${body}`
 if(!sheet.open)sheet.showModal()
 sheet.scrollTop=0
}
const field=(label,value)=>value?`<div class="field"><small>${esc(label)}</small>${esc(value)}</div>`:''
async function weekDetail(row){
 s.weekSource=row
 const date='<p>'+esc(dateText(row.day,{day:'numeric',month:'long',year:'numeric'}))+'</p>'
 const fallback=row.marks.map(m=>grade(m.value)).join(' ')
 modal(row.title,date+fallback+spinner)
 const token=sheet.firstChild
 const active=()=>sheet.open&&token===sheet.firstChild
 try{
  const records=s.test?(row.marks.length?row.marks.map(m=>({...m,marks:[String(m.value)],teacher:row.teacher,start:row.start})):
   [{marks:[],topic:'Тема лекции',teacher:'Иванова А. В.',attendance:'Присутствовал',rating:84}]):
   weekRecords(row,await dayLessons(row))
  if(!active())return
  if(!records.length)throw Error()
  const ym=month(row.day),group=s.me.group
  let timetable=s.target.id===group&&!s.target.teacher?cache['s'+ym]:null
  if(!timetable&&group&&!s.test){
   let expired=false
   const timeout=new Promise(resolve=>setTimeout(()=>{expired=true;resolve([])},1800))
   timetable=await Promise.race([schedule({id:group,title:group},ym,()=>active()&&!expired).catch(()=>[]),timeout])
   if(!active())return
  }
  const body=records.map(record=>{
   const {marks,topic,teacher,start,attendance,rating,homework}=record
   const candidates=(timetable||[]).filter(e=>e.day===row.day&&key(e.title)===key(row.title)&&(!start||e.start===start))
   const match=candidates.length===1?candidates[0]:null
   const info=[start&&match?start+' – '+match.end:start,match?.type||row.type,match?.room,match?.address].filter(Boolean).join(' · ')
   return `<section class="weekRecord"><div class="row">${marks.length?marks.map(grade).join(''):'Без оценки'}${attendance?'<small>'+esc(attendance)+'</small>':''}</div>
    ${info?'<p>'+esc(info)+'</p>':''}${field('Тема',topic||'Не указана')}${field('Преподаватель',teacher||match?.teacher)}
    ${field('Задание',homework)}${field('Рейтинг по дисциплине',String(rating??''))}</section>`
  }).join('')
  modal(row.title,date+body)
 }catch{if(active())modal(row.title,date+fallback+btn('retryWeekCell','Данные занятия недоступны · Повторить','link'))}
}
function detail(e){
 const r=e.row||(e.marks?e:null)
 const matched=e.start?e:(cache['s'+month(e.day)]||[]).find(x=>x.day===e.day&&key(x.title)===key(e.title)&&(!e.slot||x.start===e.slot))
 const time=matched?`<div class="lessonTime"><strong>${esc(matched.start)}</strong> до ${esc(matched.end)}<div>${badge(matched.type)} ${duration(minutes(matched.end)-minutes(matched.start))}</div></div>`:''
 const info=(marks,loading=false,error='')=>`<p>${esc(dateText(e.day,{day:'numeric',month:'long',year:'numeric'}))}</p>${time}
 ${field('Аудитория',[matched?.room,matched?.address].filter(Boolean).join(', '))}${field('Преподаватель',matched?.teacher||e.teacher)}${field('Заметка',e.note)}
 ${(marks||[]).map(m=>`<div class="field row">${grade(m.value)}<div><small>Тема</small>${loading?spinner:esc(m.topic||'Не указана')}${m.teacher!==matched?.teacher?'<small>'+esc(m.teacher)+'</small>':''}${!matched?esc(m.start):''}</div></div>`).join('')}
 ${error?btn('retryTopic',esc(error)+' · Повторить','link'):''}${matched?btn('remind','Добавить в календарь','primary'):''}${e.personal?btn('remove','Удалить событие','link alert'):''}`
 s.detail=matched
 s.topicSource=e
 const loading=r&&!s.test&&!r.resolved
 modal(e.title,info(r?.marks,loading))
 const token=sheet.firstChild
 if(loading)topics(r).then(m=>{
  r.marks=m;r.resolved=true
  if(sheet.open&&token===sheet.firstChild){
   modal(e.title,info(m))
   if(s.tab===1)render()
  }
 }).catch(()=>{if(sheet.open&&token===sheet.firstChild)modal(e.title,info(r.marks,false,'Темы пока недоступны'))})
}
function modalError(text){
 if(!sheet.querySelector('.alert'))sheet.insertAdjacentHTML('beforeend','<p class="alert"></p>')
 sheet.querySelector('.alert').textContent=text
}
function reminder(e){
 s.detail=e
 modal('Напоминание',`<strong>${esc(e.title)}</strong><p>${dateText(e.day)} · ${esc(e.start)} – ${esc(e.end)}</p><textarea id="note" placeholder="Заметка к занятию">${esc(e.note||'')}</textarea>${btn('calendar','Открыть календарь','primary')}`)
}
let lookupTimer,lookupRevision=0
function target(){
 s.lookupTeacher=!!s.target.teacher
 modal('Выбор расписания',segment([[0,'Группа'],[1,'Преподаватель']],+s.lookupTeacher,'directoryMode')+
  '<div class="lookupField">'+icon('user')+'<input id="lookup" autocapitalize="off" autocorrect="off" spellcheck="false" enterkeyhint="search">'+circle('lookup','search','Найти')+'</div>'+
  '<div class="lookupList">'+(s.me.group?btn('own','Моя группа · '+esc(s.me.group),'link'):'')+
  '<section id="hits" aria-live="polite"></section></div>')
 directoryMode(s.lookupTeacher)
}
function directoryMode(teacher){
 s.lookupTeacher=teacher
 const input=$('#lookup')
 input.value=''
 input.placeholder=teacher?'Фамилия преподавателя':'Номер группы'
 input.setAttribute('aria-label',input.placeholder)
 all(sheet,'.seg button').forEach((el,i)=>{
  el.classList.toggle('on',i===+teacher)
  el.setAttribute('aria-pressed',String(i===+teacher))
 })
 queueLookup()
}
function queueLookup(immediate=false){
 clearTimeout(lookupTimer)
 const revision=++lookupRevision,id=session
 const hits=$('#hits'),q=$('#lookup').value.trim(),teacher=s.lookupTeacher
 s.results=[]
 hits.replaceChildren()
 hits.parentElement.scrollTop=0
 if(q.length<2)return
 const active=()=>revision===lookupRevision&&sheet.open&&hits.isConnected&&session===id
 lookupTimer=setTimeout(async()=>{
  if(!active())return
  if(s.test){hits.textContent='Поиск доступен после входа';return}
  hits.innerHTML=spinner
  try{
   const results=await directory(q,teacher)
   if(!active())return
   s.results=results
   hits.innerHTML=results.map((r,i)=>btn('pick:'+i,esc(r.title)+(r.department?'<small>'+esc(r.department)+'</small>':''),'choice')).join('')||'Совпадений нет'
  }catch{if(active())hits.innerHTML=btn('lookup','Ошибка поиска. Повторить','link')}
 },immediate?0:400)
}
sheet.addEventListener('keydown',e=>{
 if(e.target.id==='lookup'&&e.key==='Enter'&&!e.isComposing){
  e.preventDefault();queueLookup(true);e.target.blur()
 }
})
function reset(){
 monthSeeds.clear()
 clearTimeout(paintTimer);paintTimer=null
 session++;cache={};requests={};errors={};queue=[]
}
function go(day,tick=true){
 s.browse=null;
 s.day=day;s.whole=false;if(tick)native('tick')
}
async function act(a,v,scrub=false){
 holdUntil=performance.now()+340
 const n=Number(v),e=s.entries[n],id=session
 let anim=['subject','rating','years','search','gradeSearch','edit','breaks','layout'].includes(a)?'page':''
 switch(a){
 case 'redSync':{
  if(config.redCalendar){delete config.redCalendar;delete config.redChanges;save();break}
  const choices=await native('dateCalendars')
  if(id!==session)return
  s.redChoices=choices
  return modal('Красные даты','<p>Выберите личный календарь на обоих устройствах. Существующие отметки добавятся как события на весь день. Люди с доступом к календарю могут видеть даты.</p>'+(choices.map((c,i)=>btn('redChoose:'+i,esc(c.name),'setting')).join('')||'<p>Подключите облачный календарь в настройках устройства.</p>'))
 }
 case 'redChoose':
  config.redCalendar=s.redChoices[n];config.redChanges=Object.fromEntries(config.red.map(d=>[d,true]))
  save();sheet.close();syncRed();break
 case 'layout':config.bottom=!!n;save();break
 case 'tour':beginTour();break
 case 'fold':s.tour.fold=!s.tour.fold;break
 case 'tip':tourStep(n);break
 case 'tab':updateNav(foot.firstElementChild,n);s.profileOpen=false;anim=n>s.tab?'forward':'backward';if(!n&&!s.tab){s.browse=null;s.day=today();s.mode=1;s.whole=false;s.edit=false}s.tab=n;scrollTo(0,0);break
 case 'theme':config.theme=config.theme===v?null:v;theme();save();anim='wave';break
 case 'search':s.search=!s.search;s.filter='';s.q='';break
 case 'filter':s.filter=s.types[n]||'';break
 case 'foldMonth':s.collapse=true;return act('mode',s.mode===30?'1':'30')
 case 'mode':s.browse=null;if(s.mode!==30)s.compact=s.mode;s.mode=s.mode===30&&s.whole&&n===1&&s.collapse?(s.compact||1):n;s.collapse=false;s.whole=n===30;s.edit=false;anim='expand';break
 case 'move':go(s.mode===30?addMonth(month(s.day),n)+'-01':shift(s.day,n*s.mode));s.whole=s.mode===30;anim=n>0?'left':'right';break
 case 'today':anim=s.day<today()?'left':'right';go(today());break
 case 'day':
  if(s.edit){config.red=config.red.includes(v)?config.red.filter(x=>x!==v):[...config.red,v];if(config.redCalendar)(config.redChanges??={})[v]=config.red.includes(v);save();syncRed()}
  else{anim=v===s.day?'':v>s.day?'left':'right';go(v,!scrub);if(s.mode===7)s.mode=1}
  break
 case 'edit':s.edit=!s.edit;break
 case 'whole':s.whole=true;break
 case 'refresh':
  if(s.tab===1){
   for(const k of new Set([...Object.keys(cache),...Object.keys(errors)])){
    if(s.book?k==='b':k.startsWith('j')||k.startsWith('w')){delete cache[k];delete errors[k]}
   }
  }else reset()
  break
 case 'gradeAlerts':{
  const enabled=!config.alerts
  if(enabled&&!await native('allowGrades'))return toast('Включите «Запомнить меня» при входе и разрешите уведомления')
  if(id!==session)return
  config.alerts=enabled;save();native("scheduleGrades",{enabled});if(enabled)checkGrades();break
 }
 case 'checkGrades':checkGrades();break
 case 'notices':return notices()
 case 'feed':s.people='';s.mates=!!n;anim='page';break
 case 'subject':s.openSubject=s.openSubject===s.groups[n]?null:s.groups[n];break
 case 'me':s.profileOpen=!s.profileOpen;scrollTo(0,0);anim=s.profileOpen?'forward':'backward';break
 case 'mate':modal(cache.feed.mates[n],portrait(cache.feed.mates[n],n)+field('Группа',s.me.group)+field('Курс',s.me.course));loadImages(sheet);return
 case 'orders':case 'services':case 'news':return accountPage(a,v)
 case 'external':{
  const [kind,i]=v.split(',')
  v=kind==='orders'?'student/orders':kind==='services'?'services/my/requests':'news/show/'+cache.feed.news[+i].id
 }
 case 'site':sheet.close();if(s.test)return toast('Доступно после входа в ЛКО');return native('site',{path:v})
 case 'target':return target()
 case 'directoryMode':if(!!n!==s.lookupTeacher)directoryMode(!!n);return
 case 'lookup':queueLookup(true);return
 case 'pick':case 'own':{
  const target=a==='own'?{title:s.me.group,id:s.me.group}:s.results[n]
  if(!target)return
  s.target=target;s.tab=0;s.q='';s.filter='';s.browse=null;s.whole=s.mode===30
  reset();sheet.close();break
 }
 case 'weekDay':s.weekFocus=s.weekFocus===v?null:v;break
 case 'weekCell':return weekDetail(e)
 case 'retryWeekCell':return weekDetail(s.weekSource)
 case 'weekStats':s.weekStats=!s.weekStats;break
 case 'journalView':s.weekly=!!n;anim='page';break
 case 'weekStep':s.weekFocus=null;s.weekDate=n?shift(s.weekDate||today(),7*n):today();break
 case 'book':s.book=!!n;anim='page';break
 case 'term':s.term=n;anim='page';break
 case 'years':s.all=!s.all;s.half=0;break
 case 'gradeSearch':s.gradeSearch=!s.gradeSearch;s.subjects='';break
 case 'rating':case 'breaks':config[a]=!config[a];save();break
 case 'retryTopic':return detail(s.topicSource)
 case 'lesson':case 'result':return detail(e)
 case 'exam':return modal(e.title,examBadge(e.value)+field('Форма контроля',e.type)+field('Преподаватель',e.teacher)+field('Дата сдачи',e.date)+field('Часы',e.hours)+field('Зачётные единицы',e.credits))
 case 'alarm':return reminder(e)
 case 'remind':return reminder(s.detail)
 case 'calendar':{
  const t=s.detail,stamp=time=>Date.parse(t.day+'T'+time.padStart(5,'0')+':00+03:00')
  const data={title:t.title,location:[t.room,t.address].filter(Boolean).join(', '),start:stamp(t.start),end:stamp(t.end),note:$('#note').value}
  sheet.close();return native('calendar',data)
 }
 case 'remove':config.tasks=config.tasks.filter(t=>t!==s.detail);save();sheet.close();break
 case 'logout':if(!s.test)return modal('Выйти из кабинета?', '<p>Сохранённые данные входа будут удалены с устройства.</p>'+btn('signout','Выйти','primary')+btn('close','Отмена','link'))
 case 'signout':{
  const test=s.test
  if(!test){delete config.snapshot;delete config.history;delete config.lastCheck;config.alerts=false;save()}
  reset();login();if(!test)await native('logout');return
 }
 }
 render()
 if(['mode','move','whole','today','term','book','pick','own','layout'].includes(a)||a==='day'&&!s.edit)scrollTo(0,0)
 if(a==='move'&&app.classList.contains('schedule'))app.querySelector('.lessons').scrollTop=0
 if(anim&&!matchMedia('(prefers-reduced-motion: reduce)').matches){
  if(anim==='wave')app.animate([{opacity:.65},{opacity:1}],{duration:250})
  else if(anim==='expand'){for(const el of all(app,'.calendar.full,.weekRail,.lessons'))el.animate([{opacity:.35,translate:'0 -12px'},{opacity:1,translate:'0 0'}],{duration:260,easing:'ease-out'})}
  else if(['left','right'].includes(anim)){
   if(a==='day'){
    app.querySelector('.lessons')?.animate([{opacity:.55,transform:'translateX('+(anim==='left'?16:-16)+'px)'},{opacity:1,transform:'translateX(0)'}],{duration:195,easing:'ease-out'})
   }else for(const node of all(app,'.calendar.full,.lessons')){
    node.animate([{transform:'translateX('+(anim==='left'?1:-1)*node.clientWidth+'px)'},{transform:'translateX(0)'}],{duration:310,easing:'cubic-bezier(.16,.78,.28,1)'})
   }
  }else if(a==='tab'){
   tabFade?.cancel()
   tabFade=app.animate([{opacity:.76},{opacity:1}],{duration:170,easing:'ease-out'})
  }else{
   for(const node of Array.from(app.children).slice(0,12).filter(n=>!n.matches('.tools,.hint')))node.animate([{opacity:.6,translate:'0px 7px'},{opacity:1,translate:'0px 0px'}],{duration:230,easing:'ease-out'})
  }
 }
 if(a==='term'){
  const strip=app.querySelector('.termBar .chips'),item=strip.querySelector('.on')
  strip.scrollLeft+=item.getBoundingClientRect().left-strip.getBoundingClientRect().left-(strip.clientWidth-item.offsetWidth)/2
 }
 if(a==='gradeSearch'&&s.gradeSearch)$('#subjects')?.focus()
}
document.addEventListener('change',e=>{
 const k=e.target.id
 if(k==='weekPick'&&e.target.value){s.weekFocus=null;s.weekDate=e.target.value;render();return}
 if(k==='year'||k==='half'){if(k==='year')s.half=0;s[k]=+e.target.value||0;s.all=false;render()}
})
document.addEventListener('input',e=>{
 if(e.target.matches('.inlineSearch input')){s[e.target.id]=e.target.value;filterList(e.target);return}
 if(e.target.id==='lookup')return queueLookup()
 if(e.target.id!=='query')return
 s.q=e.target.value
 const old=$('.lessons'),tmp=document.createElement('div')
 s.entries=[];tmp.innerHTML=timetable();old.replaceWith(tmp.querySelector('.lessons'))
 const selector=s.mode===30?'.calendar.full':'.weekRail'
 app.querySelector(selector).replaceWith(tmp.querySelector(selector))
 mountRail()
})
let point
// Restrict a drag to the row it started on. Read geometry only once.
function beginPick(day,touch){
 const grid=day.parentElement
 const i=Array.prototype.indexOf.call(grid.children,day),start=i-i%7
 const row=Array.from(grid.children).slice(start,start+7).filter(el=>el.matches('.date'))
 const first=row[0].getBoundingClientRect(),last=row[row.length-1].getBoundingClientRect()
 const original=grid.querySelector('.date.selected')
 point={x:touch.clientX,y:touch.clientY,row,original,current:original,
  left:first.left,width:(last.right-first.left)/row.length,grid,heading:grid.querySelector('small.bold')}
}
function highlight(p,cell){
 if(p.current===cell)return
 p.current?.classList.remove('selected')
 cell?.classList.add('selected')
 p.current=cell
 if(!p.grid.closest('.full')){
  p.grid.querySelector('small.bold')?.classList.remove('bold')
  const label=cell?p.grid.children[p.row.indexOf(cell)]:p.heading
  label?.classList.add('bold')
 }
}
function pickAt(p,x){
 const index=Math.max(0,Math.min(p.row.length-1,Math.floor((x-p.left)/p.width)))
 const cell=p.row[index]
 if(!cell||cell===p.current)return
 highlight(p,cell)
 native('tick')
}
function clearDrag(){
 if(point?.row){highlight(point,point.original);point=null;return}
 for(const el of all(app,'.dragging')){el.style.removeProperty('translate');el.classList.remove('dragging')}
 point=null
}
app.addEventListener('touchstart',e=>{
 clearDrag()
 if(s?.tab!==0||e.touches.length!==1||e.target.closest('input,.chips,.hint,select'))return
 const day=e.target.closest('.date')
 if(day)return beginPick(day,e.touches[0])
 if(s.edit&&e.target.closest('.calendar'))return
 const touch=e.touches[0]
 // Include the gutters, space between cards and unused space on short days.
 if(!e.target.closest('.lessons,.calendar.full')){
  if(e.target!==app)return
  const area=app.querySelector('.lessons').getBoundingClientRect()
  if(touch.clientY<area.top-12||(innerWidth>=740&&touch.clientX<area.left-11))return
 }
 point={x:touch.clientX,y:touch.clientY}
},{passive:true})
app.addEventListener('touchmove',e=>{
 if(!point)return
 if(e.touches.length!==1)return clearDrag()
 const x=e.touches[0].clientX-point.x,y=e.touches[0].clientY-point.y
 if(!point.active&&Math.abs(y)>8&&Math.abs(y)>=Math.abs(x))return clearDrag()
 if(!point.active&&(Math.abs(x)<6||Math.abs(x)<1.25*Math.abs(y)))return
 point.active=true
 if(e.cancelable)e.preventDefault()
 if(point.row)return pickAt(point,e.touches[0].clientX)
 if(!matchMedia('(prefers-reduced-motion: reduce)').matches)
  for(const node of all(app,'.calendar.full,.lessons')){
   node.classList.add('dragging');node.style.translate=Math.max(-120,Math.min(x*.55,120))+'px 0'
  }
},{passive:false})
app.addEventListener('touchcancel',clearDrag)
app.addEventListener('touchend',e=>{
 if(!point)return
 const x=e.changedTouches[0].clientX-point.x,y=e.changedTouches[0].clientY-point.y
 if(point.row){
  const p=point
  point=null
  if(!p.active&&!(Math.abs(x)>8&&Math.abs(x)>1.25*Math.abs(y)))return
  if(e.cancelable)e.preventDefault()
  if(!p.grid.isConnected||!s||s.tab!==0)return
  pickAt(p,e.changedTouches[0].clientX)
  if(p.current)act('day',p.current.dataset.a.slice(4),true)
  return
 }
 const sideways=Math.abs(x)>42&&Math.abs(x)>Math.abs(y)*1.4
 if((point.active||sideways)&&e.cancelable)e.preventDefault()
 clearDrag()
 if(sideways)act('move',x<0?1:-1)
},{passive:false})
setInterval(()=>{if(s?.tab===0&&!sheet.open)schedulePaint('clock')},60000)


async function checkAccount(){
 if(!s||s.test)return
 const id=session
 try{
  const me=profile(await request('user/profile'))
  if(id===session)start(me,false)
 }catch{if(id===session)login('Войдите в личный кабинет повторно')}
}

function readArchive(entries){
 const sections=new Map()
 function add(label,title,body){
  if(!title)return
  if(!sections.has(label))sections.set(label,new Map())
  const rows=sections.get(label)
  if(rows.size>=3000)return
  const row=[String(title).slice(0,240),body.filter(Boolean).join(' · ').slice(0,600)]
  rows.set(JSON.stringify(row),row)
 }
 for(const entry of entries){
  try{
   const url=new URL(entry.request.url),content=entry.response.content
   if(!['http://lko.vrngmu.ru','https://lko.vrngmu.ru'].includes(url.origin)||entry.response.status!==200||!content?.text||content.text.length>5000000)continue
   const path=url.pathname
   if(!/^\/(journal\/get|student\/book\/list|student\/orders|services\/my\/requests|schedule\/(groups|teachers)\/list|livewire\/message\/schedule-(group|teacher)-main)$/.test(path))continue
   const raw=content.encoding==='base64'?new TextDecoder().decode(Uint8Array.from(atob(content.text),c=>c.charCodeAt(0))):content.text
   if(path==='/journal/get'){
    const data=JSON.parse(raw)
    for(const lesson of values(data.lessons)){
     for(const [day,items] of Object.entries(lesson.items||{})){
      for(const row of journalRows({lessons:[{...lesson,items:{[day]:items}}]},month(day)))add('Журнал',row.title,[day,row.marks.map(m=>m.value).join(', ')])
     }
    }
   }else if(path==='/student/book/list'){
    for(const r of bookRows(raw))add('Зачётка',r.title,[r.term+' семестр',r.date,r.type,r.value,r.teacher])
   }else if(path==='/student/orders'){
    for(const tr of all(parse(raw),'tbody tr')){
     const c=Array.from(tr.cells,x=>x.textContent.trim())
     add('Приказы',c[2],[c[0],c[1],c[3]])
    }
   }else if(path==='/services/my/requests'){
    for(const el of all(parse(raw),'.py-5.border-b[x-data]'))add('Услуги',txt(el,'.cursor-pointer .font-semibold'),[el.textContent.trim()])
   }else{
    const components=path.startsWith('/livewire/')?[JSON.parse(raw)]:all(parse(raw),'[wire\\:initial-data]').map(el=>JSON.parse(el.getAttribute('wire:initial-data')))
    for(const c of components){
     const rows=c.serverMemo?.data?.events
     if(rows)for(const e of events(rows))add(path.includes('teacher')?'Преподаватели':'Расписание',e.title,[e.day,e.start,e.end,e.room,e.teacher,e.group])
    }
   }
  }catch{}
 }
 return [...sections].map(([label,rows])=>({label,rows:[...rows.values()]}))
}
function showArchive(index){
 if(!archive)return
 const sec=archive[index]
 app.innerHTML='<header><h2>Архив HAR</h2>'+btn('login','Закрыть','link')+'</header><div class="chips">'+archive.map((x,i)=>btn('archiveTab:'+i,x.label,i===index?'on':'')).join('')+'</div><input id="archiveFilter" type="search" placeholder="Поиск"><section id="archiveRows"></section>'
 const input=$('#archiveFilter')
 input.oninput=()=>{
  const q=key(input.value),list=sec.rows.filter(r=>key(r.join(' ')).includes(q))
  const root=$('#archiveRows')
  root.innerHTML=''
  let n=0
  function append(){
   root.querySelector('button')?.remove()
   root.insertAdjacentHTML('beforeend',list.slice(n,n+50).map(([title,t])=>'<section class="panel"><strong>'+esc(title)+'</strong><p>'+esc(t)+'</p></section>').join(''))
   n+=50
   if(n<list.length){const more=document.createElement('button');more.textContent='Показать ещё';more.onclick=append;root.append(more)}
  }
  append()
 }
 input.oninput()
 scrollTo(0,0)
}
document.addEventListener('change',async e=>{
 if(e.target.id!=='archiveFile'||!e.target.files.length)return
 const file=e.target.files[0]
 if(file.size>80000000)return login('Архив больше 80 МБ')
 const id=++session
 app.innerHTML=opening()
 try{
  const data=JSON.parse(await file.text())
  if(id!==session)return
  archive=readArchive(data.log.entries)
  if(!archive.length)throw Error()
  showArchive(0)
 }catch{login('Не найдены поддерживаемые данные ВГМУ в HAR')}
})
