'use strict'
const native=(op,data={})=>window.webkit.messageHandlers.lko.postMessage({op,...data})
const parse=html=>new DOMParser().parseFromString(html,'text/html')
const all=(node,selector)=>Array.from(node.querySelectorAll(selector))
const txt=(node,selector)=>node.querySelector(selector)?.textContent.trim()||''
const values=obj=>Object.values(obj||{})
const pad=n=>String(n).padStart(2,'0')
const iso=d=>d.toISOString().slice(0,10)
const shift=(day,n)=>iso(new Date(Date.parse(day)+n*86400000))
const monday=day=>shift(day,-((new Date(day).getUTCDay()+6)%7))
const month=d=>d.slice(0,7)
const addMonth=(ym,n)=>{let d=new Date(ym+'-01');d.setUTCMonth(d.getUTCMonth()+n);return month(iso(d))}
const delta=(a,b)=>(Number(b.slice(0,4))-Number(a.slice(0,4)))*12+Number(b.slice(5,7))-Number(a.slice(5,7))
const today=()=>iso(new Date(Date.now()+10800000))
const key=s=>s.trim().toLowerCase().replace(/\s+/g,' ')
const calendarDate=s=>s.includes('.')?s.split('.').reverse().map(pad).join('-'):s.slice(0,10)
const person=p=>typeof p==='string'?p:p?.fio||[p?.emp_last||p?.last_name,p?.emp_first||p?.first_name,p?.emp_middle||p?.middle_name].filter(Boolean).join(' ')
async function request(path,obj){
 const data=await native('request',{path,body:obj?JSON.stringify(obj):''})
 if(data==='SESSION_EXPIRED')throw Error('Сеанс завершён. Откройте профиль и войдите снова.')
 return obj?JSON.parse(data):data
}
function profile(html){
 const doc=parse(html),n=doc.querySelector('.tandem-profile-main-name')
 const out={name:n?.firstChild?.textContent?.trim()||n?.textContent?.trim(),group:'',course:0,faculty:'',number:''}
 for(const node of all(doc,'.w-full.pt-3')){
  const label=txt(node,'.text-xs.text-gray-600').toLowerCase(),value=txt(node,'.text-indigo-900')
  if(label.includes('группа'))out.group=value
  if(label.includes('курс'))out.course=parseInt(value)||0
  if(/факультет|подразделение/.test(label))out.faculty=value
  if(/личный номер|лицевой номер/.test(label))out.number=value
 }
 if(!out.group)out.group=all(doc,'span.truncate').map(x=>x.textContent.trim()).find(s=>/^Студент\s*\|/.test(s))?.split('|')[1]?.trim()||''
 if(!out.name)throw Error('Не удалось прочитать профиль. Проверьте вход в кабинет.')
 return out
}
async function component(path,name,seed){
 if(seed)return fromMemo(name,seed)
 const doc=parse(await request(path))
 for(const el of all(doc,'[wire\\:initial-data]')){
  let obj
  try{obj=JSON.parse(el.getAttribute('wire:initial-data'))}catch{continue}
  if(obj.fingerprint?.name!==name)continue
  return fromMemo(name,obj)
 }
 throw Error('Раздел ЛКО недоступен. Проверьте вход.')
}
function fromMemo(name,obj){
  let {fingerprint,serverMemo}=obj
  return {snapshot:()=>({fingerprint,serverMemo}),get data(){return serverMemo.data},async call(method,...params){
   const search=method==='search'
   const payload={id:crypto.getRandomValues(new Uint16Array(1))[0].toString(16),...(search?{name:'search',value:params[0]}:{method,params})}
   const r=await request('livewire/message/'+name,{fingerprint,serverMemo,updates:[{type:search?'syncInput':'callMethod',payload}]})
   if(!r.serverMemo)throw Error('Нет данных от ЛКО')
   serverMemo={...serverMemo,...r.serverMemo,data:{...serverMemo.data,...r.serverMemo.data}}
   return serverMemo.data
  }}
}
function events(obj){
 if(!obj||typeof obj!=='object')throw Error('Нет ответа с расписанием')
 const result=[]
 function read(row){
  if(!row||typeof row!=='object')return
  if(!row.discipline){values(row).forEach(read);return}
  let names=typeof row.teachers==="string"?[row.teachers]:row.teachers||[]
  if(!Array.isArray(names))names=names.fio||names.last_name?[names]:values(names)
  result.push({title:row.discipline,day:calendarDate(row.date||''),start:row.startTime?.slice(0,5)||'',end:row.endTime?.slice(0,5)||'',
   room:row.classroom||'',address:row.address||'',type:row.groupType||'',group:row.group||'',teacher:names.map(person).filter(Boolean).join(', ')})
 }
 read(obj)
 return result.sort((a,b)=>(a.day+a.start.padStart(5,'0')).localeCompare(b.day+b.start.padStart(5,'0')))
}
async function directory(query,teacher){
 const c=await component(teacher?'schedule/teachers/list':'schedule/groups/list',teacher?'schedule-teacher-main':'schedule-group-main')
 if(teacher&&c.data.teacher)await c.call('resetSearch')
 const data=await c.call('search',teacher?query:query.toUpperCase())
 return values(teacher?data.teachersList:data.groupList).map(t=>({teacher,department:teacher&&typeof t.department==='string'?t.department:'',id:teacher?t.id:t.group_title,title:teacher?person(t):t.group_title})).filter(t=>t.title&&t.id)
}
// A snapshot is scoped to the current account and schedule. Each request
// gets its own cursor so concurrent next/previous month reads never share writes.
const monthSeeds=new Map()
async function schedule(target,ym,active){
 const id=JSON.stringify([!!target.teacher,target.id])
 let closest=null,distance=Infinity
 for(const entry of monthSeeds.values()){
  const d=Math.abs(delta(entry.month,ym))
  if(entry.id===id&&d<distance){closest=entry;distance=d}
 }
 try{return await readSchedule(target,ym,active,id,closest?.seed)}
 catch(error){
  if(!active()||!closest||error.message.includes('Сеанс'))throw error
  monthSeeds.delete(closest.month)
  return readSchedule(target,ym,active,id,null)
 }
}
async function readSchedule(target,ym,active,id,seed){
 const t=target.teacher,field=t?'teacher':'group'
 if(!target.id)throw Error('Выберите группу через поиск')
 const c=await component(t?'schedule/teachers/list':'schedule/groups/list',t?'schedule-teacher-main':'schedule-group-main',seed)
 if(String(c.data[field])!==String(target.id)){
  if(t&&c.data.teacher)await c.call('resetSearch')
  await c.call('search',t?target.title.split(' ')[0]:target.id)
  await c.call('set',target.id)
 }
 const current=()=>c.data.year+'-'+pad(c.data.month?.number)
 for(let i=0;current()!==ym;i++){
  if(!active()||i>=24)throw Error('Не удалось перейти к выбранному месяцу')
  const old=current()
  await c.call(old<ym?'addMonth':'minusMonth')
  if(current()===old)throw Error('Месяц недоступен')
 }
 if(String(c.data[field])!==String(target.id))throw Error('Уточните группу или преподавателя')
 if(!active())return []
 const result=events(c.data.events).filter(e=>month(e.day)===ym&&(t||!e.group||e.group.split(',').some(g=>key(g)===key(target.id))))
 monthSeeds.delete(ym)
 monthSeeds.set(ym,{id,month:ym,seed:c.snapshot()})
 if(monthSeeds.size>6)monthSeeds.delete(monthSeeds.keys().next().value)
 return result
}
function teacherLabel(x){
 if(!x)return ''
 for(const k of ['teachers','teacher','teacher_fio','teacherFio','teacher_name','teacherName','teacher_full_name','lecturer','employee_fio']){
  const v=x[k]
  if(v){
   const labels=(Array.isArray(v)?v:[v]).map(o=>person(o)||o.full_name||o.name||person(o.user)).filter(Boolean)
   if(labels.length)return labels.join(', ')
  }
 }
 return [x.teacher_last_name,x.teacher_first_name,x.teacher_middle_name].filter(Boolean).join(' ')
}
function journalRows(data,ym){
 if(!data.lessons||data.cacheBuilding===true&&!values(data.lessons).length)throw Error('Журнал ещё формируется')
 const rows=[]
 for(const source of values(data.lessons)){
  for(const [day,items] of Object.entries(source.items||{})){
   if(ym&&month(day)!==ym)continue
   const marks=[]
   const events=values(items)
   events.forEach((event,index)=>{
    const first=marks.length
    const add=(m,value,at=marks.length)=>marks.splice(at,0,{value,index,ids:[m.id,event.id,m.lesson_id,event.lesson_id].filter(v=>v!=null).map(String),teacher:teacherLabel(m)||teacherLabel(event),start:event.start_date?.slice(11,16)})
    for(const m of values(event.marks)){
     const raw=String(m?.mark_value_standard??'').trim()
     if(raw)add(m,/^(h|н|нб|н\/б|отсутствие|отсутствовала?)$/iu.test(raw)?'Н':raw)
    }
    const flag=String(event.absent??'').trim()
    if((Number(flag)>0||/^(true|да|h|н|нб|н\/б|absent|отсутствие|отсутствовала?)$/iu.test(flag))&&!marks.some(m=>m.index===index&&m.value==='Н'))add(event,'Н',first)
   })
   if(marks.length)rows.push({source,day,marks,eventCount:events.length,title:source.title,rating:source.rating})
  }
 }
 return rows.sort((a,b)=>b.day.localeCompare(a.day))
}
function journalPayload(interval,date){
 const start=monday(today()),period=d=>d.split('-').map(Number).reduce((a,b)=>a-b)
 const numPeriod=interval==='week'?(Date.parse(monday(date))-Date.parse(start))/604800000:delta(month(today()),date)
 return {startPeriod:period(start),endPeriod:period(shift(start,6)),numPeriod,
  interval,col:7,search:'',lectures:false,seminars:false,practices:false,laboratories:false}
}
function weekRows(data,start){
 if(data.days?.length&&data.days[0].full!==start)throw Error('Журнал вернул другую неделю')
 const end=shift(start,6),bySource=new Map()
 for(const row of journalRows(data)){
  if(!bySource.has(row.source))bySource.set(row.source,new Map())
  bySource.get(row.source).set(row.day,row)
 }
 return values(data.lessons).map(source=>{
  const cells=new Map()
  for(const [day,events] of Object.entries(source.items||{})){
   if(day>=start&&day<=end&&values(events).length)cells.set(day,bySource.get(source)?.get(day)||{source,day,title:source.title,marks:[]})
  }
  const summary=[['Рейтинг',source.rating],['Средний балл',source.avg_mark],['Пропуски',source.count_absent]]
   .filter(([,v])=>v!=null&&v!=='').map(([label,v])=>label+' '+v).join('  ·  ')
  return {title:source.title,cells,summary}
 })
}
async function journalWeek(start){
 const payload=journalPayload('week',start)
 let data=await request('journal/get',payload)
 if(!values(data.lessons).length){
  await new Promise(resolve=>setTimeout(resolve,300))
  data=await request('journal/get',payload)
 }
 return weekRows(data,start)
}
async function journal(ym){
 const payload=journalPayload('month',ym)
 const first=await request('journal/get',payload)
 if(!values(first.lessons).length&&ym<=month(today())){
  await new Promise(resolve=>setTimeout(resolve,700))
  return journalRows(await request('journal/get',payload),ym)
 }
 return journalRows(first,ym)
}
async function dayLessons(row){
 const c=await component('journal','journal-grid')
 const data=await c.call('showDayLessons',row.source,row.day)
 return values(data.itemElement).filter(i=>i.start_date?.slice(0,10)===row.day)
}
function weekRecords(row,items){
 const events=values(row.source.items[row.day])
 return items.filter(i=>i.start_date?.slice(0,10)===row.day).map(i=>{
  const marks=row.marks.filter(m=>m.ids.includes(String(i.id))||
   (events.length===1&&items.length===1&&(i.id==null||events[0].id==null))).map(m=>m.value)
  const absent=String(i.absent??'').trim().toLowerCase()
  if((Number(absent)>0||['true','h','н','нб','н/б','да','absent'].includes(absent))&&!marks.includes('Н'))marks.unshift('Н')
  const attendance=marks.includes('Н')?'Отсутствовал':['false','0'].includes(absent)?'Присутствовал':''
  const time=i.start_date.slice(11,16)
  return {marks,attendance,topic:i.subject,start:time==='00:00'?'':time,
   teacher:teacherLabel(i)||person(i),rating:i.rating??row.source.rating,homework:typeof i.homework==='string'?i.homework:''}
 })
}
async function topics(row){
 const items=await dayLessons(row)
 return row.marks.map(m=>{
  const hit=m.ids.map(id=>items.find(i=>String(i.id)===id)).find(Boolean)||(items.length===1?items[0]:null)
  return {...m,topic:hit?.subject||'',teacher:teacherLabel(hit)||m.teacher||person(hit),start:hit?.start_date?.slice(11,16)||m.start||''}
 })
}
function bookRows(html){
 const doc=parse(html),rows=[],seen=new Set()
 const clean=node=>node?.textContent.replace(/\s+/g,' ').trim()||''
 for(const table of all(doc,'table')){
  const course=table.closest('[x-show*="-course"]')
  const year=Number(course?.getAttribute('x-show').match(/(\d+)-course/)?.[1]||1)
  const block=table.closest('[x-data*="open"]')||table.parentElement
  const label=all(block,'.cursor-pointer,h2,h3,h4,summary,caption,button').map(clean).find(t=>/семестр/i.test(t))||clean(table.previousElementSibling)||clean(block).slice(0,120)
  const half=Number(label.match(/(\d+)\s*(?:-?[йы]+)?\s*семестр/i)?.[1]||label.match(/семестр\s*№?\s*(\d+)/i)?.[1]||1)
  const term=half>2?half:(year-1)*2+half
  for(const tr of table.rows){
   const cols=Array.from(tr.cells,clean)
   if(tr.querySelector('th')||cols.length<6)continue
   if(cols.length>=8&&/^\d+\.?$/.test(cols[0]))cols.shift()
   const [title,type,hours,credits,date,value,teacher='']=cols
   if(!title||/^дисциплина$/i.test(title)||(!course&&!/семестр/i.test(label)&&!/зач[её]т|экзамен|практик|курсов/i.test(type)))continue
   const id=JSON.stringify([term,...cols])
   if(!seen.has(id)){seen.add(id);rows.push({title,type,hours,credits,date,value,teacher,term})}
  }
 }
 if(!rows.length&&!/нет записей|нет данных|записей нет|данные отсутствуют/i.test(doc.body.textContent))
  throw Error('Зачётка: не удалось прочитать таблицы ('+all(doc,'table').length+' шт.)')
 return rows
}

function dashboard(html){
 const doc=parse(html),news=[],seen=new Set()
 let mates=[],notices=null,photos=[],groups=[]
 for(const el of all(doc,'*').filter(node=>node.hasAttribute('wire:initial-data'))){
  const raw=el.getAttribute('wire:initial-data')
  if(raw.includes('user-notifications-menu')){
   const area=el.querySelector('.overflow-y-auto')
   if(area)notices=Array.from(area.children,n=>n.textContent.trim()).filter(t=>t&&!/^нет уведомлений/i.test(t))
  }
  if(raw.includes('groupMates'))try{
   const obj=JSON.parse(raw),list=(obj.serverMemo?.data||obj.data)?.groupMates
   if(Array.isArray(list)){
    const people=list.filter(m=>m?.full_name)
    groups=[...new Set(people.map(m=>m.group).filter(Boolean))]
    mates=people.map(m=>m.full_name)
    photos=people.map(m=>{
     if(!m.photo_url)return null
     try{
      const url=new URL(m.photo_url,'http://lko.vrngmu.ru/')
      return url.origin==='http://lko.vrngmu.ru'&&url.pathname!=='/avatar'&&!url.username&&!url.password?{image:url.href,portrait:true}:null
     }catch{return null}
    })
   }
  }catch{}
 }
 for(const a of all(doc,'a[href*="/news/show/"]')){
  const id=a.getAttribute('href').match(/\/news\/show\/(\d+)/)?.[1]
  if(!id||seen.has(id))continue
  seen.add(id)
  news.push({id,image:a.querySelector('img')?.getAttribute('src')||'',title:txt(a,'p')||a.textContent.trim(),date:txt(a,'.text-slate-900.text-xs')})
 }
 return {news,mates,notices,photos,groups}
}
