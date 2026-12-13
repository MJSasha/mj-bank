/* Данные в макетах относятся к одному демонстрационному дню. */
const banks = window.MJ_BANKS;
const countries = {RU:'Россия', KZ:'Казахстан', RS:'Сербия'};
const examples = [
  {id:'ru-tbank', title:'На зиму', money:'450 000 ₽', code:'RUB', amount:450000, rate:'14,5 %', start:'18 июня', end:'18 декабря', short:'18 дек', days:5, term:'183 дня', month:11, day:18, progress:97},
  {id:'kz-kaspi', title:'Резерв', money:'1 200 000 ₸', code:'KZT', amount:1200000, rate:'13,0 %', start:'28 сентября', end:'28 декабря', short:'28 дек', days:15, term:'91 день', month:11, day:28, progress:84},
  {id:'rs-raif', title:'На переезд', money:'240 000 RSD', code:'RSD', amount:240000, rate:'4,0 %', start:'20 июля', end:'20 января', short:'20 янв', days:38, term:'184 дня', month:0, day:20, progress:79}
];
const paths = {
  wallet:'M3 7h16a2 2 0 0 1 2 2v10H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h12v3 M21 11h-5v4h5',
  calendar:'M4 5h16v15H4z M8 3v5m8-5v5M4 10h16m-12 4h2m3 0h2',
  settings:'M4 6h5m4 0h7M4 12h9m4 0h3M4 18h2m4 0h10 M9 4v4m4 2v4M6 16v4',
  back:'m14 5-7 7 7 7M7 12h13',next:'m9 6 6 6-6 6',plus:'M12 5v14M5 12h14',
  bell:'M5 17h14l-2-3v-4a5 5 0 0 0-10 0v4z M10 20q2 2 4 0',
  clock:'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0z M12 7v6l4 2',
  edit:'m4 16 11-11 4 4L8 20H4z M13 7l4 4', check:'m4 12 5 5L20 6',search:'M16 10a6 6 0 1 1-12 0 6 6 0 0 1 12 0z M15 15l6 6',
  bank:'m3 9 9-6 9 6z M5 20h14M7 11v6m5-6v6m5-6v6',repeat:'M5 8h13l-3-3m4 11H6l3 3 M19 8v4M5 16v-4',
  eye:'M2 12q10-14 20 0-10 14-20 0z M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',download:'M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4'
};
const icon = key => '<svg class="ico" aria-hidden="true" viewBox="0 0 24 24"><path d="'+paths[key]+'"/></svg>';
const escapeText = value => String(value).replace(/[&<>"']/g,ch=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]));
const bankBy = id => banks.find(b=>b.id===id);
function badge(bank){return '<span class="bankicon">'+(bank?.icon?'<img alt="" src="banks/'+bank.icon+'">':escapeText(bank?.name.slice(0,2).toUpperCase()||'МБ'))+'</span>'}
const actions = (name, label, target) => '<button class="ib" title="'+label+'" aria-label="'+label+'" data-go="'+target+'">'+icon(name)+'</button>';
const status = '<div class="status"><span>09:41</span><svg aria-hidden="true" viewBox="0 0 46 15" fill="currentColor"><path d="M1 4q7-6 14 0l-7 8zM17 12l10-10v10zM33 4h2V2h4v2h2v9h-8z"/></svg></div>';
function nav(active){return '<nav class="nav" aria-label="Разделы">'+[['home','wallet','Вклады'],['calendar','calendar','Календарь'],['offers','search','Поиск вкладов'],['settings','settings','Настройки']].map(([dest,g,label])=>'<button data-go="'+dest+'" aria-label="'+label+'" title="'+label+'" aria-current="'+(active===dest)+'"><span>'+icon(g)+'</span></button>').join('')+'</nav>'}
function backHead(title,dest,extra=''){return '<div class="top backhead">'+actions('back','Назад',dest)+'<span class="smalltitle">'+title+'</span><div class="right">'+extra+'</div></div>'}
function section(title,extra=''){return '<div class="section"><strong>'+title+'</strong><small>'+extra+'</small></div>'}
function field(label,value){return '<div class="field"><small>'+label+'</small><b>'+value+'</b></div>'}
function setting(g,label,desc,dest){return '<button class="setting" data-go="'+dest+'">'+icon(g)+'<span><b>'+label+'</b><small>'+desc+'</small></span><span class="end">'+icon('next')+'</span></button>'}
function engrave(){
  const loops=[];
  for(let i=0;i<30;i++){
    const pts=[];
    for(let j=0;j<=420;j++){
      const a=j*Math.PI/210, r=58+i*1.07+Math.cos(14*a+i*.17)*(12+i*.10)+Math.cos(7*a)*4;
      pts.push((120+Math.cos(a)*r).toFixed(1)+','+(120+Math.sin(a)*r).toFixed(1));
    }
    loops.push('<polygon points="'+pts.join(' ')+'"/>');
  }
  return '<svg class="engraving" aria-hidden="true" viewBox="0 0 240 240" fill="none" stroke="currentColor" stroke-width=".65">'+loops.join('')+'</svg>';
}
const rosette=engrave();
function depositRow(d){const b=bankBy(d.id);return '<button class="row" data-go="detail" data-id="'+d.id+'">'+badge(b)+'<span><b>'+b.name+'</b><small>'+d.title+'</small></span><span class="end"><b>'+d.money+'</b><small>до '+d.short+' · '+d.rate+'</small></span></button>'}
function home(s){
  const d=examples[0];
  return {head:'<div class="top"><span class="word"><em>MJ</em>Bank</span><button class="action" data-go="form">'+icon('plus')+'Вклад</button></div>',body:'<h1>Мои вклады</h1><button class="certificate" data-go="detail" data-id="'+d.id+'">'+rosette+'<span class="cue">'+icon('clock')+'Ближайшее закрытие</span><span class="due-date"><b>18</b><span>декабря</span></span><span class="countdown">Через 5 дней</span><span class="cert-foot">'+badge(bankBy(d.id))+'Т-Банк <span class="end">450 000 ₽</span>'+icon('next')+'</span></button>'+section('На вкладах')+'<div class="strip">'+examples.map(d=>'<div class="metric"><small>'+d.code+'</small><b>'+d.amount.toLocaleString('ru-RU')+'</b></div>').join('')+'</div>'+section('Активные вклады','3 вклада')+'<div class="panel">'+examples.map(depositRow).join('')+'</div><button class="discover" data-go="offers">'+icon('search')+'Поиск вкладов'+icon('next')+'</button>',nav:'home'}
}
function detail(s){
 const d=examples.find(d=>d.id===s.id)||examples[0], b=bankBy(d.id);
 return {head:backHead('Вклад','home',actions('edit','Редактировать вклад','edit')),body:'<div class="detailhead"><div class="brandline">'+badge(b)+b.name+' · '+countries[b.country]+'</div><h1>'+d.title+'</h1><div class="amount">'+d.money+'</div></div><div class="term"><span class="cue">'+icon('calendar')+'До '+d.end+'</span><div class="dots" style="--progress:'+d.progress+'%"></div><div class="dates"><span>'+d.start+'</span><span>Осталось '+d.days+' '+'дней'+'</span></div></div>'+section('Условия')+'<div class="panel">'+field('Годовая ставка',d.rate)+field('Срок',d.term)+field('Выплата процентов','В конце срока')+field('Автопродление','Выключено')+'</div>'+section('Напоминания')+'<div class="panel">'+setting('bell',reminderSummary(s),'По времени устройства','reminders')+'</div><button class="wide theme" data-go="close">Отметить закрытие</button>'}
}
function reminderSummary(s){return s.enabled&&s.days.length?s.days.slice().sort((a,b)=>b-a).map(x=>({0:'В день окончания',1:'За день',3:'За 3 дня',7:'За неделю'}[x])).join(' · '):'Выключены'}
function toggle(label,on,data){return '<button class="switchline '+(on?'on':'')+'" style="width:100%" role="switch" aria-checked="'+on+'" '+data+'><b>'+label+'</b><span class="switch"></span></button>'}
function reminders(s){
 const d=examples.find(d=>d.id===s.id)||examples[0];
 const next=[...s.days].filter(day=>day<=d.days).sort((a,b)=>b-a)[0];
 const nextDate = next!==undefined ? new Date(Date.UTC(d.month===0?2027:2026,d.month,d.day-next)).toLocaleDateString('ru-RU',{day:'numeric',month:'long',timeZone:'UTC'}) : null;
 return {head:backHead('Вклад','detail'),body:'<h1>Напоминания</h1><p class="sub">'+bankBy(d.id).name+' · '+d.title+'</p>'+section('О закрытии')+'<div class="panel">'+toggle('Уведомлять',s.enabled,'data-toggle="enabled"')+'</div>'+(s.enabled?section('Когда напомнить')+'<div class="panel timing">'+[7,3,1,0].map(day=>'<button class="setting" role="checkbox" aria-checked="'+s.days.includes(day)+'" data-day="'+day+'"><span>'+({0:'В день окончания',1:'За день',3:'За 3 дня',7:'За неделю'}[day])+'</span><span class="end '+(s.days.includes(day)?'selected':'')+'">'+(s.days.includes(day)?icon('check'):'')+'</span></button>').join('')+'</div>'+section('Время на устройстве')+'<div class="panel"><label class="field"><small>По местному времени</small><span class="date-control"><b>'+s.time+'</b>'+icon('clock')+'<input aria-label="Время напоминания" type="time" value="'+s.time+'" data-time></span></label></div>':'')+(s.enabled&&nextDate?'<div class="callout"><div class="cue">'+icon('bell')+'Ближайшее уведомление</div><p>'+nextDate+' около '+s.time+'</p></div>':'')};
}
function calendar(s){
 const month=s.month===0?0:11,year=month===0?2027:2026,monthname=month===0?'Январь 2027':'Декабрь 2026',events=examples.filter(d=>d.month===month);
 const lead=(new Date(year,month,1).getDay()+6)%7,dates=Array.from({length:31},(_,i)=>'<span class="day '+(month===11&&i===12?'today ':'')+(events.some(d=>d.day===i+1)?'event':'')+'">'+(i+1)+'</span>').join('');
 return {head:'<div class="top"><span class="word"><em>MJ</em>Bank</span></div>',body:'<h1>Календарь</h1><div class="panel" style="padding:12px"><div class="calendar-head"><h2>'+monthname+'</h2><button class="ib" data-month aria-label="'+(month===11?'Январь':'Декабрь')+'">'+icon(month===11?'next':'back')+'</button></div><div class="calgrid">'+['П','В','С','Ч','П','С','В'].map(x=>'<span class="dow">'+x+'</span>').join('')+'<span></span>'.repeat(lead)+dates+'</div><div class="cal-legend"><span><i class="legend-today"></i>Сегодня</span><span><i class="legend-event"></i>Закрытие вклада</span></div></div>'+section('Закрытия в этом месяце')+events.map(d=>'<p class="hint">'+d.end+'</p><div class="panel">'+depositRow(d)+'</div>').join(''),nav:'calendar'};
}
function bankList(s){const q=(s.query||'').toLocaleLowerCase().trim();const matching=banks.filter(b=>b.country===s.country&&(b.name+' '+b.aliases).toLocaleLowerCase().includes(q));return (matching.length?'<div class="panel">'+matching.map(b=>'<button class="row" data-bank="'+b.id+'">'+badge(b)+'<b>'+b.name+'</b><span class="end">'+icon('next')+'</span></button>').join('')+'</div>':'<p class="hint">Совпадений нет</p>')+'<button class="theme wide" data-go="custom">Свой банк</button>'}
function picker(s){return {head:backHead('Новый вклад','form'),body:'<h1>Выбор банка</h1><label class="search">'+icon('search')+'<input data-search aria-label="Найти банк" placeholder="Название банка" value="'+escapeText(s.query||'')+'"></label><div class="chips">'+Object.entries(countries).map(([k,v])=>'<button data-country="'+k+'" class="'+(k===s.country?'active':'')+'">'+v+'</button>').join('')+'</div><div data-results>'+bankList(s)+'</div>'}}
function form(s){
 const edit=s.view==='edit',d=edit?(examples.find(d=>d.id===s.id)||examples[0]):examples[1],b=bankBy(s.formBank)||bankBy(d.id);
 if(!s.draft)s.draft={title:d.title,amount:d.amount.toLocaleString('ru-RU'),currency:d.code,rate:d.rate.replace(' %',''),start:{'ru-tbank':'2026-06-18','kz-kaspi':'2026-09-28','rs-raif':'2026-07-20'}[d.id],end:{'ru-tbank':'2026-12-18','kz-kaspi':'2026-12-28','rs-raif':'2027-01-20'}[d.id]};
 const input=(name,label,type='text')=>{
   const native='<input required aria-label="'+label+'" data-draft="'+name+'" type="'+type+'" value="'+escapeText(s.draft[name])+'">';
   const value=type==='date'?'<span class="date-control"><b>'+(s.draft[name]?s.draft[name].split('-').reverse().join('.'):'Выбрать')+'</b>'+icon('calendar')+native+'</span>':native;
   return '<label class="field"><small>'+label+'</small>'+value+'</label>';
 };
 const currencies=['RUB','KZT','RSD','EUR','USD'].map(c=>'<option '+(s.draft.currency===c?'selected':'')+'>'+c+'</option>').join('');
 return {head:backHead('Вклады',edit?'detail':'home'),body:'<h1>'+(edit?'Изменить вклад':'Новый вклад')+'</h1><div class="panel"><button class="row" data-go="picker">'+badge(s.customBank?{name:s.customBank}:b)+'<span><small>Банк</small><b>'+escapeText(s.customBank||b.name)+'</b></span><span class="end">'+icon('next')+'</span></button></div>'+section('Условия вклада')+'<div class="panel draft">'+input('title','Название')+input('amount','Сумма')+'<label class="field"><small>Валюта</small><select data-draft="currency">'+currencies+'</select></label>'+input('rate','Ставка, % годовых')+input('start','Открыт','date')+input('end','До','date')+'</div>'+section('Напоминания')+'<div class="panel">'+setting('bell',reminderSummary(s),'По времени устройства','reminders')+'</div><p class="hint" data-error role="status"></p><button class="action wide" data-save>Сохранить вклад</button>'}
}
function saved(s){
 const b=bankBy(s.formBank)||bankBy('kz-kaspi'),v=s.draft,date=new Date(v.end+'T12:00:00').toLocaleDateString('ru-RU',{day:'numeric',month:'long',year:'numeric'});
 return {head:backHead('Новый вклад','form'),body:'<h1>Вклад сохранён</h1><div class="panel"><div class="row">'+badge(s.customBank?{name:s.customBank}:b)+'<span><small>'+escapeText(s.customBank||b.name)+'</small><b>'+escapeText(v.title)+'</b></span></div>'+field('Сумма',Number(v.amount.replace(/\s/g,'').replace(',','.')).toLocaleString('ru-RU')+' '+v.currency)+field('До',date)+field('Напоминания',reminderSummary(s))+'</div>'};
}
function custom(s){return {head:backHead('Выбор банка','picker'),body:'<h1>Свой банк</h1><label class="search"><input data-custom placeholder="Название банка" aria-label="Название банка"></label><p class="hint">'+countries[s.country]+' · Значок будет создан из названия.</p><button class="action wide" data-use-custom>Выбрать банк</button>'}}
function settings(s){return {head:'<div class="top"><span class="word"><em>MJ</em>Bank</span></div>',body:'<h1>Настройки</h1>'+section('Уведомления')+'<div class="panel">'+setting('bell','О закрытии вкладов','Настройки Android','blocked')+'</div>'+section('Приложение')+'<div class="panel">'+setting('download','Обновления','Проверка и установка APK','update')+'</div>',nav:'settings'}}
function closed(s){return {head:backHead('Вклад','detail'),body:'<h1>Отметить закрытие?</h1><p class="hint">Вклад перейдёт в архив и исчезнет из итогов. Будущие напоминания будут отменены.</p><div class="panel">'+depositRow(examples.find(d=>d.id===s.id)||examples[0])+'</div><button class="action wide" data-go="archive">В архив</button><button class="wide theme" data-go="detail">Отмена</button>'}}
function archive(s){const d=examples.find(d=>d.id===s.id)||examples[0];return {head:backHead('Вклады','home'),body:'<h1>Архив</h1><div class="panel"><div class="row">'+badge(bankBy(d.id))+'<span><b>'+d.title+'</b><small>Закрыт 13 декабря</small></span><b class="end">'+d.money+'</b></div></div>'}}
function empty(){return {head:'<div class="top"><span class="word"><em>MJ</em>Bank</span></div>',body:'<h1>Мои вклады</h1><div class="empty">'+icon('wallet')+'<h2>Добавьте первый вклад</h2><p>Укажите банк и дату окончания, чтобы получить напоминание.</p><button class="action" data-go="form">'+icon('plus')+'Добавить вклад</button></div>',nav:'home'}}
function blocked(){return {head:backHead('Напоминания','reminders'),body:'<h1>Уведомления отключены</h1><div class="callout"><div class="cue">'+icon('bell')+'Android блокирует уведомления</div><p>Разрешите MJ Bank присылать напоминания. Сроки вкладов доступны в календаре.</p></div><div class="panel" style="margin-top:16px">'+setting('calendar','Открыть календарь','Посмотреть ближайшие даты','calendar')+'</div><button class="action wide" data-go="permission">Настройки уведомлений</button>'}}
function notice(){return {head:'',body:'<p class="preview-time">09:00</p><p class="sub">Четверг, 17 декабря</p><div class="notification"><div class="brandline"><img src="brand/mj-bank.svg" alt="">MJ Bank · сейчас</div><h3>Вклад заканчивается завтра</h3><p>Т-Банк · «На зиму»<br>Дата окончания — 18 декабря.</p><button data-go="detail">Открыть вклад</button></div>'}}
function update(){return {head:backHead('Настройки','settings'),body:'<h1>Обновления</h1><div class="panel">'+field('Установлена версия','1.0.0')+field('Автопроверка','Включена')+'</div><p class="hint">Новая версия появится здесь после проверки.</p><button data-go="latest" class="action wide">Проверить обновления</button>'}}
function latest(){return {head:backHead('Обновления','update'),body:'<h1>Установлена актуальная версия</h1><p class="sub">MJ Bank 1.0.0</p>'}}
function permission(){return {head:backHead('Android','blocked'),body:'<h1>Уведомления приложения</h1><div class="panel"><div class="field"><b>MJ Bank</b></div>'+toggle('Разрешить уведомления',false,'data-go="reminders"')+'</div>'}}
const views={home,saved,detail,reminders,calendar,picker,form,edit:form,custom,settings,close:closed,archive,empty,blocked,notice,update,latest,permission,start:home};
const boards=[
 ['Вклады',[['home','Портфель','Смахните влево, чтобы открыть календарь'],['detail','Карточка вклада','Условия и дата окончания'],['reminders','Напоминания','Расписание одного вклада']]],
 ['Добавление',[['empty','Первый запуск','Пустой портфель'],['picker','Банк','Поиск в трёх странах'],['form','Новый вклад','Пример заполнения']]],
 ['Сроки',[['calendar','Календарь','События по месяцам'],['notice','Уведомление Android','Пример на разблокированном устройстве'],['blocked','Нет разрешения','Возврат к системным настройкам']]],
 ['Запуск',[['start','Холодный запуск','Повторите переход в портфель'],['settings','Настройки','Уведомления и обновления'],['update','Обновления','Экран проверки версии']]]
];
let states=[];
function render(i){const s=states[i],v=views[s.view](s),el=document.querySelectorAll('.phone')[i];el.innerHTML=status+v.head+'<div class="screen-body">'+v.body+'</div>'+(v.nav?nav(v.nav):'')+'<div class="gesture"></div>';}
function board(n){
 document.querySelector('#pages').innerHTML=boards.map(([label],i)=>'<button aria-pressed="'+(n===i)+'" data-board="'+i+'">'+label+'</button>').join('');
 states=boards[n][1].map(([view,,,initial])=>({view,id:'ru-tbank',enabled:true,days:[3,1],time:'09:00',country:'RU',month:11,...initial}));
 document.querySelector('#gallery').innerHTML=boards[n][1].map(([view,title,caption],i)=>'<figure><div class="phone" data-index="'+i+'"></div><figcaption><strong>'+title+'</strong>'+caption+(view==='start'?' · <button class="replay" data-replay>Повторить</button>':'')+'</figcaption></figure>').join('');
 states.forEach((_,i)=>render(i));if(n===3)playStartup(document.querySelector('.phone'));
}
document.addEventListener('click',e=>{
 if(e.target.matches('.date-control input')){try{e.target.showPicker()}catch{}return}
 const t=e.target.closest('button');if(!t)return;
 if(t.dataset.board!==undefined){board(Number(t.dataset.board));return}
 if(t.id==='theme'){const light=document.body.classList.toggle('light');t.textContent=light?'Тёмная тема':'Светлая тема';return}
 if(t.hasAttribute('data-replay')){playStartup(document.querySelector('.phone'));return}
 const phone=t.closest('.phone');if(!phone)return;const i=Number(phone.dataset.index),s=states[i];
 if(t.dataset.id)s.id=t.dataset.id;
 if(t.hasAttribute('data-save')){
   const v=s.draft,number=x=>Number(x.trim().replace(/\s/g,'').replace(',','.'));
   const err=!v.title.trim()?'Введите название вклада.':!(number(v.amount)>0)?'Укажите сумму больше нуля.':!v.rate.trim()||!Number.isFinite(number(v.rate))||number(v.rate)<0?'Проверьте годовую ставку.':!v.start||!v.end||v.end<=v.start?'Дата окончания должна быть позже открытия.':'';
   if(err){phone.querySelector('[data-error]').textContent=err;return}
   s.view='saved';render(i);return
 }
 if(t.dataset.go){if(t.dataset.go==='picker'){s.formReturn=s.view;s.country=(bankBy(s.formBank)||bankBy(s.view==='edit'?s.id:'kz-kaspi')).country}if(t.dataset.go==='edit'){s.draft=null;s.formBank=s.id;s.customBank=''}if(t.dataset.go==='reminders')s.reminderReturn=s.view;s.view=(s.view==='reminders'&&t.dataset.go==='detail'&&['form','edit'].includes(s.reminderReturn))?s.reminderReturn:t.dataset.go}
 else if(t.dataset.country){s.country=t.dataset.country;s.query=''}
 else if(t.dataset.bank){s.formBank=t.dataset.bank;s.customBank='';s.view=s.formReturn||'form'}
 else if(t.hasAttribute('data-use-custom')){const input=phone.querySelector('[data-custom]');if(!input.value.trim()){input.focus();return}s.customBank=input.value.trim();s.view=s.formReturn||'form'}
 else if(t.dataset.toggle)s.enabled=!s.enabled;
 else if(t.dataset.day!==undefined){const day=Number(t.dataset.day);s.days=s.days.includes(day)?s.days.filter(x=>x!==day):s.days.concat(day)}
 else if(t.hasAttribute('data-month'))s.month=s.month===11?0:11;else return;
 render(i)
});
document.addEventListener('input',e=>{const p=e.target.closest('.phone');if(!p)return;const s=states[Number(p.dataset.index)];if(e.target.dataset.draft){s.draft[e.target.dataset.draft]=e.target.value;if(e.target.type==='date')e.target.parentNode.querySelector('b').textContent=e.target.value.split('-').reverse().join('.')}if(e.target.hasAttribute('data-search')){s.query=e.target.value;p.querySelector('[data-results]').innerHTML=bankList(s)}if(e.target.hasAttribute('data-time')&&e.target.value){s.time=e.target.value;render(Number(p.dataset.index))}});
board(0);
