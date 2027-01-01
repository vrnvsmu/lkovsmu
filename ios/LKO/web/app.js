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
function toast(t){clearTimeout(timer);if(sheet.open){let el=sheet.querySelector('.alert')||sheet.appendChild(document.createElement('p'));el.className='alert';el.textContent=t;return}$('#toast').textContent=t;timer=setTimeout(()=>$('#toast').textContent='',3200)}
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

const range=n=>Array.from({length:n},(_,i)=>i)
const dateText=(day,options={day:'numeric',month:'long'})=>new Date(day).toLocaleDateString('ru-RU',{...options,timeZone:'UTC'})
const capital=t=>t[0].toUpperCase()+t.slice(1)
const days=ym=>range(+shift(addMonth(ym,1)+'-01',-1).slice(-2)).map(i=>ym+'-'+pad(i+1))
const exam=t=>/зач[её]т|экзамен/i.test(t)
const grade=v=>`<b class="grade g${Number(v)}">${esc(v)}</b>`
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
   type:['Практика','Зачёт','Экзамен'][i],marks:[[10,8],[5],[8,4,5,10]][i].map((value,j)=>({value,topic:[['Нарушения кровообращения','Воспаление'],['Общая фармакология'],['Асептика','Антисептика','Гемостаз','Перевязки']][i][j]})),rating:[92,88,96][i]}))
 })
 return result
}
let queue=[],running=0
function pump(){
 while(queue.length&&running<2){
  const job=queue.shift()
  if(job.id!==session)continue
  running++;job.run().finally(()=>{running--;pump()})
 }
}
function loadData(k,fn){
 if(cache[k]||requests[k]||errors[k])return
 const id=session,token=requests[k]={}
 const active=()=>session===id&&requests[k]===token
 queue.push({id,async run(){
  if(!active())return
  try{
   let result
   try{result=await fn(active)}catch(err){
    if(!k.startsWith('j')||!active())throw err
    await new Promise(r=>setTimeout(r,900));result=await fn(active)
   }
   if(active())cache[k]=result
  }catch(err){if(active())errors[k]=err.message||'Нет связи с ЛКО'}
  if(active()){delete requests[k];if(document.activeElement?.id!=='query')render()
   else document.activeElement.addEventListener('blur',()=>setTimeout(()=>{if(s&&id===session)render()},160),{once:true})}
 }})
 pump()
}
function marksFor(ym){
 const k='j'+ym
 if(s.test)cache[k]??=examples(ym).filter(e=>e.day<=today())
 else loadData(k,()=>journal(ym))
 return cache[k]||[]
}
function lessons(ym){
 const k='s'+ym
 if(s.test)cache[k]??=examples(ym)
 else loadData(k,active=>schedule(s.target,ym,active))
 const own=s.target.id===s.me.group&&!s.target.teacher
 const rows=own?marksFor(ym):[]
 return [...(cache[k]||[]).map(e=>({...e,row:rows.find(r=>r.day===e.day&&key(r.title)===key(e.title))})),...config.tasks.filter(t=>month(t.day)===ym)].sort((a,b)=>(a.day+a.start).localeCompare(b.day+b.start))
}
function dataStatus(keys){
 const err=keys.find(k=>errors[k])
 return err?btn('refresh',esc(errors[err])+' · Повторить','notice'):keys.some(k=>requests[k])?spinner:''
}
const segment=(list,val,action)=>`<div class="seg">${list.map(([id,text,label])=>btn(action+':'+id,text,id===val?'on':'',label)).join('')}</div>`
const themes=()=>segment([['light',icon('sun'),'Светлая тема'],['dark',icon('moon'),'Тёмная тема']],config.theme,'theme')
const arrows=()=>`<div class="row">${circle('move:-1','prev','Назад')}${circle('move:1','next','Вперёд')}</div>`
const controls=()=>`<div class="row">${circle('search','search','Поиск',s.search)}${circle('site:dashboard','bell','Новости')}</div>`
function calendar(dates,list,full){
 const offset=full?(new Date(dates[0]).getUTCDay()+6)%7:0
 return `<section class="calendar ${full?'full':''}"><div class="grid">${['Пн','Вт','Ср','Чт','Пт','Сб','Вс'].map((t,i)=>'<small class="'+(i===(new Date(s.day).getUTCDay()+6)%7?'bold':'')+'">'+t+'</small>').join('')}${'<i></i>'.repeat(offset)}${dates.map(day=>{
  const events=list.filter(e=>e.day===day),count=events.length
  return btn('day:'+day,`<span style="--angle:${Math.min(count,4)*90}deg">${+day.slice(-2)}${count?`<sup class="${events.some(e=>exam(e.type))?'alert':''}">${count}</sup>`:''}${events.some(e=>e.row)?'<i></i>':''}</span>`,
  ['date',day===s.day&&!s.whole?'selected':'',config.red.includes(day)?'marked':'',count?'busy':''].join(' '),dateText(day))
 }).join('')}</div></section>`
}
const minutes=t=>Number(t.slice(0,2))*60+Number(t.slice(3,5))
const duration=n=>[n>=60?Math.floor(n/60)+' ч':'',n%60?n%60+' мин':''].join(' ').trim()
function card(e){
 const active=e.day===today()&&e.start<=currentTime()&&currentTime()<e.end
 const id=s.entries.push(e)-1
 const marks=e.row?.marks.slice(0,4)||[]
 return `<article class="card ${active?'live':''}"><aside>${active?'<small>Сейчас</small>':''}<div class="time">${esc(e.start)}<small>${esc(e.end)}</small></div>${circle('alarm:'+id,'bell','Добавить в календарь')}</aside>
 ${btn('lesson:'+id,`<div class="info"><strong>${esc(e.title)}</strong><div class="meta">${badge(e.type)}<small>${esc(e.room)}</small></div><small>${esc(e.teacher||e.note)}</small></div>${marks.length?`<div class="marks n${marks.length}">${marks.map(m=>grade(m.value)).join('')}</div>`:''}`,'open')}</article>`
}
function timetable(){
 const full=s.mode===30,ym=month(s.day)
 const dates=full?days(ym):range(7).map(i=>shift(monday(s.day),i))
 const months=[...new Set(dates.map(month))]
 const list=months.flatMap(lessons)
 const keys=months.flatMap(m=>['s'+m,'j'+m])
 let title=full?capital(dateText(s.day,{month:'long'}))+' <em>'+ym.slice(0,4)+'</em>':s.day===today()?'Сегодня':dateText(s.day)
 const types=[...new Set(list.map(e=>e.type).filter(Boolean))]
 const search=s.search?`<div class="row find"><input id="query" placeholder="Поиск по расписанию" value="${esc(s.q)}">${circle('target','user','Группа или преподаватель')}${circle('refresh','refresh','Обновить')}</div><div class="chips">${['',...types].map(t=>btn('filter:'+types.indexOf(t),esc(t||'Все'),s.filter===t?'on':'')).join('')}</div>`:''
 s.types=types
 const shown=list.filter(e=>(s.mode===7||s.whole||e.day===s.day)&&(!s.filter||s.filter===e.type)&&key([e.title,e.teacher,e.room,e.note].join(' ')).includes(key(s.q)))
 const state=dataStatus(keys)
 return `<header>${btn('mode:'+(full?1:30),title+icon(full?'up':'down'),'title')}${full?circle('edit',s.edit?'check':'edit','Отметить дни',s.edit)+arrows():controls()}</header>
 ${s.edit?'<p class="alert">Выберите даты для красной отметки</p>':''}
 ${calendar(dates,list,full)}
 <div class="row bar">${segment([[1,'1д'],[7,'7д'],[30,'30д']],s.mode,'mode')}${themes()}${full?controls():arrows()}</div>
 ${search}<div class="row spread">${full?btn('whole','Весь месяц','link'):''}${s.target.id!==s.me.group?btn('target',esc(s.target.title),'link'):''}${btn('today','Сегодня','link')}</div>
 ${state}<section class="lessons">${shown.map((e,i)=>{
 const prev=shown[i-1],newDay=prev?.day!==e.day
 const gap=newDay?0:minutes(e.start)-minutes(prev.end)
 return (newDay&&s.mode!==1?'<h3>'+capital(dateText(e.day,{weekday:'long',day:'numeric',month:'short'}))+'</h3>':gap>0&&config.breaks&&!s.filter&&!s.q?'<div class="gap">Перерыв · '+duration(gap)+'</div>':'')+card(e)
 }).join('')||(!state?'<p>Занятий нет</p>':'')}</section>`
}

const yearLabel=y=>y+'/'+String(y+1).slice(-2)
const select=(id,options,value)=>`<select aria-label="${id==='year'?'Год':'Семестр'}" id="${id}">${options.map(([v,t])=>`<option value="${v}" ${value===v?'selected':''}>${t}</option>`).join('')}</select>`
const head=t=>`<header><h2>${t}</h2>${themes()}${circle('refresh','refresh','Обновить')}</header>`
function grades(){
 const years=range(Math.min(10,s.me.course||6)).map(i=>academic()-i)
 let top=head('Успеваемость')+segment([[0,'Журнал'],[1,'Зачётка']],+s.book,'book')
 if(s.book){
  if(s.test)cache.b=subjects.map((title,i)=>({title,term:5,type:i?'Экзамен':'Зачёт',value:i?'Отлично':'Зачтено',date:'18.12.'+academic(),teacher:'Иванова Е. А.',hours:144,credits:4}))
  else loadData('b',async()=>bookRows(await request('student/book/list')))
  const all=cache.b||[],terms=[...new Set(all.map(r=>r.term))].sort((a,b)=>b-a)
  const term=s.term||terms[0]
  return top+'<div class="chips">'+terms.map(t=>btn('term:'+t,t+' семестр',term===t?'on':'')).join('')+'</div>'+dataStatus(['b'])+(all.filter(e=>e.term===term).map(e=>btn('exam:'+(s.entries.push(e)-1),`<strong>${esc(e.title)}</strong><p>${esc(e.type)} · ${esc(e.date)}</p>${badge(e.value)}`,'panel exam')).join('')||(!dataStatus(['b'])?'<p>Записей пока нет</p>':''))
 }
 const months=(s.all?years:[s.year]).flatMap(y=>range(12).reverse().filter(i=>!s.half||s.half===(i<5?1:2)).map(i=>addMonth(y+'-09',i))).filter(m=>m<=month(today()))
 const rows=months.flatMap(marksFor).sort((a,b)=>b.day.localeCompare(a.day))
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
 return top+`<div class="filters">${select('year',s.all?[[0,'Год'],...years.map(y=>[y,yearLabel(y)])]:years.map(y=>[y,yearLabel(y)]),s.all?0:s.year)}${select('half',[[0,'Семестр'],[1,'Осенний'],[2,'Весенний']],s.half)}${btn('years','Все годы',s.all?'on':'')}</div>
 <div class="row summary"><b>Оценок · ${rows.reduce((n,r)=>n+r.marks.length,0)}</b>${btn('rating',(config.rating?'☑':'☐')+' Рейтинг','link')}</div>${state}
 ${Array.from(map.values()).map(g=>`<section class="panel"><div class="row summary"><div><strong>${esc(g.title)}</strong><small>${g.sub}</small></div>${config.rating?grade(g.rating??'—'):''}</div>${g.rows.map(r=>btn('result:'+(s.entries.push(r)-1),`<span>${esc(r.day.split('-').reverse().join('.'))}</span>${r.marks.map(m=>grade(m.value)).join('')}`,'result')).join('')}</section>`).join('')||(!state?'<p>Нет оценок за этот период</p>':'')}`
}
const setting=(a,t,enabled)=>btn(a,esc(t)+`<i class="toggle ${enabled?'yes':''}"></i>`,'setting')
function cabinet(){
 const me=s.me
 return head('Мой профиль')+`<div class="panel"><strong>${esc(me.name)}</strong><p>${esc(me.faculty)}</p>${esc([me.group,me.course?me.course+' курс':'',s.test?'Демоверсия':''].filter(Boolean).join(' · '))}</div>
 <h3>Личный кабинет</h3><section class="panel">${[['user/profile','Профиль ВГМУ'],['student/orders','Приказы'],['services/my/requests','Заявки и услуги'],['dashboard','Новости и уведомления']].map(([path,label])=>btn('site:'+path,label+icon('next'),'setting')).join('')}</section>
 <h3>Расписание</h3><section class="panel">${setting('breaks','Показывать перерывы',config.breaks)}${btn('target','Группа или преподаватель'+icon('next'),'setting')}</section>
 ${btn('logout',s.test?'Выйти из демоверсии':'Выйти из аккаунта','primary')}<p>ЛКО ВГМУ · iOS 2.7.7</p>`
}
function render(){
 if(!s)return
 s.entries=[]
 app.innerHTML=[timetable,grades,cabinet][s.tab]()
 foot.innerHTML=`<nav>${['Расписание','Успеваемость','Профиль'].map((t,i)=>btn('tab:'+i,icon(['cal','star','user'][i])+(s.tab===i?'<b>'+t+'</b>':''),s.tab===i?'active':'',t)).join('')}</nav>${circle('add','plus','Добавить событие',true)}`
}
function modal(title,body){
 sheet.innerHTML=`<header><h2>${esc(title)}</h2>${circle('close','close','Закрыть')}</header>${body}`
 if(!sheet.open)sheet.showModal()
 sheet.scrollTop=0
}
const field=(label,value)=>value?`<div class="field"><small>${esc(label)}</small>${esc(value)}</div>`:''
function detail(e){
 const r=e.row||(e.marks?e:null)
 const matched=e.start?e:(cache['s'+month(e.day)]||[]).find(x=>x.day===e.day&&key(x.title)===key(e.title))
 const time=matched?matched.start+' – '+matched.end:''
 const info=(marks,loading=false,error='')=>`${matched?badge(matched.type):''}${field('Дата и время',dateText(e.day,{day:'numeric',month:'long',year:'numeric'})+'  '+time)}
 ${field('Аудитория',[matched?.room,matched?.address].filter(Boolean).join(', '))}${field('Преподаватель',matched?.teacher||e.teacher)}${field('Заметка',e.note)}
 ${(marks||[]).map(m=>`<div class="field row">${grade(m.value)}<div><small>Тема</small>${loading?spinner:esc(m.topic||'Не указана')}${m.teacher!==matched?.teacher?'<small>'+esc(m.teacher)+'</small>':''}${!matched?esc(m.start):''}</div></div>`).join('')}
 ${esc(error)}${matched?btn('remind','Добавить в календарь','primary'):''}${e.personal?btn('remove','Удалить событие','link alert'):''}`
 s.detail=matched
 const loading=r&&!s.test
 modal(e.title,info(r?.marks,loading))
 const token=sheet.firstChild
 if(loading)topics(r).then(m=>{if(sheet.open&&token===sheet.firstChild)modal(e.title,info(m))}).catch(()=>{if(sheet.open&&token===sheet.firstChild)modal(e.title,info(r.marks,false,'Темы пока недоступны'))})
}
function reminder(e){
 s.detail=e
 modal('Напоминание',`<strong>${esc(e.title)}</strong><p>${dateText(e.day)} · ${esc(e.start)} – ${esc(e.end)}</p><textarea id="note" placeholder="Заметка к занятию">${esc(e.note||'')}</textarea>${btn('calendar','Открыть календарь iPhone','primary')}`)
}
function target(){
 modal('Чьё расписание?',btn('own',esc(s.me.group||'Моя группа'),'link')+`<input id="lookup" placeholder="Группа или фамилия"><div class="row summary">${btn('lookup:0','Группы','link')}${btn('lookup:1','Преподаватели','link')}</div><section id="hits"></section>`)
}
function reset(){
 session++;cache={};requests={};errors={};queue=[]
}
function go(day){
 s.day=day;s.whole=false;native('tick')
}
async function act(a,v){
 const n=Number(v),e=s.entries[n],id=session
 let anim=''
 switch(a){
 case 'tab':s.tab=n;scrollTo(0,0);anim='page';break
 case 'theme':config.theme=v;theme();save();anim='wave';break
 case 'search':s.search=!s.search;s.filter='';s.q='';break
 case 'filter':s.filter=s.types[n]||'';break
 case 'mode':s.mode=n;s.whole=n===30;s.edit=false;anim='expand';break
 case 'move':go(s.mode===30?addMonth(month(s.day),n)+'-01':shift(s.day,n*s.mode));s.whole=s.mode===30;anim=n>0?'left':'right';break
 case 'today':go(today());break
 case 'day':
  if(s.edit){config.red=config.red.includes(v)?config.red.filter(x=>x!==v):[...config.red,v];save()}
  else{go(v);if(s.mode===7)s.mode=1}
  break
 case 'edit':s.edit=!s.edit;break
 case 'whole':s.whole=true;break
 case 'refresh':reset();break
 case 'site':if(s.test)return toast('Доступно после входа в ЛКО');return native('site',{path:v})
 case 'target':return target()
 case 'lookup':{
  if(s.test)return toast('Поиск доступен после входа')
  const q=$('#lookup').value.trim(),hits=$('#hits')
  if(q.length<2)return toast('Введите хотя бы два символа')
  hits.innerHTML=spinner
  try{const results=await directory(q,!!n);if(id!==session||!hits.isConnected)return
   s.results=results;hits.innerHTML=results.map((r,i)=>btn('pick:'+i,esc(r.title),'setting')).join('')||'Ничего не найдено'
  }catch{hits.textContent='Не удалось выполнить поиск'}
  return
 }
 case 'pick':case 'own':s.target=a==='own'?{title:s.me.group,id:s.me.group}:s.results[n];s.tab=0;reset();sheet.close();break
 case 'book':s.book=!!n;break
 case 'term':s.term=n;break
 case 'years':s.all=!s.all;s.half=0;break
 case 'rating':case 'breaks':config[a]=!config[a];save();break
 case 'lesson':case 'result':return detail(e)
 case 'exam':return modal(e.title,badge(e.value)+field('Форма контроля',e.type)+field('Преподаватель',e.teacher)+field('Дата сдачи',e.date)+field('Часы',e.hours)+field('Зачётные единицы',e.credits))
 case 'alarm':return reminder(e)
 case 'remind':return reminder(s.detail)
 case 'calendar':{
  const t=s.detail,stamp=time=>Date.parse(t.day+'T'+time.padStart(5,'0')+':00+03:00')
  const data={title:t.title,location:[t.room,t.address].filter(Boolean).join(', '),start:stamp(t.start),end:stamp(t.end),note:$('#note').value}
  sheet.close();return native('calendar',data)
 }
 case 'add':return modal('Новое событие',`<input id="name" placeholder="Название" maxlength="160"><label>Дата<input type="date" id="day" value="${s.day}"></label><div class="row"><label>Начало<input type="time" id="from" value="10:00"></label><label>Конец<input type="time" id="to" value="11:00"></label></div><textarea id="note" placeholder="Заметка"></textarea>${btn('create','Сохранить','primary')}`)
 case 'create':{
  const t={personal:true,title:$('#name').value.trim(),day:$('#day').value,start:$('#from').value,end:$('#to').value,note:$('#note').value,type:'Личное'}
  if(!t.title||!t.day||!t.start||t.end<=t.start)return toast('Проверьте название, дату и время')
  config.tasks.push(t);save();s.tab=0;s.mode=1;s.q=s.filter='';go(t.day);sheet.close();break
 }
 case 'remove':config.tasks=config.tasks.filter(t=>t!==s.detail);save();sheet.close();break
 case 'logout':{
  const test=s.test
  reset();login();if(!test)await native('logout');return
 }
 }
 render()
 if(anim){app.classList.remove('page','wave');void app.offsetHeight;const el=['page','wave'].includes(anim)?app:$('.calendar');if(el)el.classList.add(anim)}
}
document.addEventListener('change',e=>{
 const k=e.target.id
 if(k==='year'||k==='half'){s[k]=+e.target.value;s.all=false;render()}
})
document.addEventListener('input',e=>{
 if(e.target.id!=='query')return
 s.q=e.target.value
 const old=$('.lessons'),tmp=document.createElement('div')
 s.entries=[];tmp.innerHTML=timetable();old.replaceWith(tmp.querySelector('.lessons'))
})
let point
app.addEventListener('touchstart',e=>point=e.target.closest('.calendar')?e.touches[0]:null,{passive:true})
app.addEventListener('touchend',e=>{
 if(!point)return
 const x=e.changedTouches[0].clientX-point.clientX,y=e.changedTouches[0].clientY-point.clientY
 if(Math.abs(x)>45&&Math.abs(x)>Math.abs(y)*1.5)act('move',x<0?1:-1)
 point=null
},{passive:true})
setInterval(()=>{if(s?.tab===0&&!sheet.open&&document.activeElement?.id!=='query')render()},60000)

function restoringSession(){
 app.innerHTML='<section class="login">'+spinner+'<p>Проверяем вход в ЛКО…</p>'+btn('login','Открыть вход','link')+'</section>'
}
async function checkAccount(){
 if(!s||s.test)return
 const id=session
 try{
  const me=profile(await request('user/profile'))
  if(id===session)start(me,false)
 }catch{if(id===session)login('Войдите в личный кабинет повторно')}
}
