// Снимок публичных источников для макета. Метаданные не обновляются в браузере.
const offerDirectory={
  RS:[
    {bank:'rs-yettel',title:'Динарский вклад на год',currency:'RSD',rate:'5,20',months:12,url:'https://www.yettelbank.rs/stanovnistvo/ponuda/stednja/orocena-dinarska-stednja-na-12-meseci/',conditions:'60 000–2 400 000 RSD. Нужны счёт Yettel и активное приложение. Досрочное закрытие — 1% годовых.',route:'Действующий клиент может перейти по ссылке банка в приложение. Новому клиенту сначала потребуется счёт.'},
    {bank:'rs-aik',title:'Вклад с переводом зарплаты',currency:'RSD',rate:'6,00',months:12,url:'https://www.aikbank.rs/stanovnistvo/stednja/orocena-stednja/',conditions:'Специальные условия при размещении до 31.12.2026. Нужно перевести зарплату в AikBank в течение 60 дней и получать её там весь срок вклада.',route:'На странице банка можно оставить заявку на связь. Возможность завершить оформление онлайн уточняет банк.'},
    {bank:'rs-intesa',title:'Онлайн-вклад Intesa Mobi',url:'https://www.bancaintesa.rs/stanovnistvo.html/digitalno-bankarstvo/online-orocena-stednja.html',conditions:'У показанной на сайте акции срок до 11 декабря 2026. Действующие условия смотрите в приложении.',route:'Intesa Mobi → каталог продуктов → сбережения. Подтверждение договора — в приложении банка.'}
  ],
  RU:[
    {bank:'ru-tbank',title:'Вклад Т-Банка',currency:'RUB',url:'https://www.tbank.ru/savings/deposit/',conditions:'Итоговая ставка зависит от суммы, срока и условий пополнения. Банк рассчитывает её при оформлении.',route:'Откройте форму на странице продукта или раздел «Накопления» в приложении Т-Банка.'},
    {bank:'ru-alfa',title:'Альфа-Вклад',url:'https://alfabank.ru/make-money/deposits/alfa/',conditions:'Ставка зависит от выбранного срока и условий вклада. Уточните доступные варианты в калькуляторе банка.',route:'Выберите условия на странице продукта и перейдите к оформлению в Альфа-Онлайн или приложении банка.'}
  ],
  KZ:[
    {bank:'kz-kaspi',title:'Накопительный Kaspi Депозит',currency:'KZT',url:'https://kaspi.kz/savedeposit',conditions:'Проверьте сумму пополнения, день продления и условия досрочного снятия.',route:'На странице продукта нажмите «Открыть Накопительный Депозит». В Kaspi.kz путь начинается в разделе «Мой Банк».'},
    {bank:'kz-halyk',title:'Депозиты Halyk',url:'https://hlb.halykbank.kz/deposit/srochnye-vklady',conditions:'У банка есть разные сроки и валюты. При сравнении используйте срок и ГЭСВ выбранного договора.',route:'Halyk → Депозиты → Открыть депозит. Выберите условия и подтвердите договор в Halyk.'}
  ]
};

const offersByBank = new Map(Object.values(offerDirectory).flat().map(o => [o.bank, o]));
const snapshotLabel = 'Условия на 13 декабря 2026';
function offerTerms(o) {
  if (o.bank === 'rs-intesa') return 'Акция завершилась';
  if (o.bank === 'rs-aik') return '12 месяцев · перевод зарплаты';
  if (o.bank === 'rs-yettel') return '12 месяцев · от 60 000 RSD';
  return 'Актуальные условия в банке';
}
function offerResults(s) {
  const words = (s.offerQuery || '').trim().toLowerCase().split(/\s+/);
  const list = [...offersByBank.values()].filter(o => {
    const bank = bankBy(o.bank);
    const text = [bank.name, bank.aliases, countries[bank.country], o.title, o.currency, offerTerms(o)].join(' ').toLowerCase();
    return (!s.market || bank.country === s.market) && words.every(word => text.includes(word));
  });
  if (!list.length) return '<div class="empty"><h2>Предложений не найдено</h2><p>Попробуйте другое название или страну.</p><button class="theme" data-reset-search>Сбросить поиск</button></div>';
  const selected = s.comparison || [];
  const rows = list.map(o => {
    const bank = bankBy(o.bank);
    const checked = selected.includes(o.bank);
    return '<div class="offer-row"><button class="row" data-offer="'+o.bank+'">'+badge(bank)+'<span><small>'+bank.name+' · '+bank.country+'</small><b>'+o.title+'</b><small>'+offerTerms(o)+'</small></span><span class="end">'+(o.rate?'<b>'+o.rate+' %</b>':icon('next'))+'</span></button><button class="pick-offer" data-pick="'+o.bank+'" aria-label="Сравнить: '+bank.name+'" aria-pressed="'+checked+'" '+(!checked&&selected.length===2?'disabled':'')+'>'+icon(checked?'check':'plus')+'</button></div>';
  });
  return section('Предложения',String(list.length))+'<div class="panel">'+rows.join('')+'</div>';
}
function offers(s) {
  const chips = [['','Все страны'], ...Object.entries(countries)].map(([code,label]) => '<button class="'+(code===(s.market||'')?'active':'')+'" data-market="'+code+'">'+label+'</button>').join('');
  const count = (s.comparison || []).length;
  return {head:'<div class="top"><span class="word"><em>MJ</em>Bank</span></div>',nav:'offers',body:'<h1>Поиск вкладов</h1><label class="search">'+icon('search')+'<input type="search" data-offer-query aria-label="Банк или название вклада" placeholder="Банк или название вклада" value="'+escapeText(s.offerQuery||'')+'"></label><div class="chips">'+chips+'</div><p class="sub">'+snapshotLabel+'</p><button class="compare-button" data-go="compare" '+(count!==2?'disabled':'')+'>Сравнить предложения · '+count+'/2</button><div data-offer-results>'+offerResults(s)+'</div>'};
}
function offerDetail(s) {
  const o=offersByBank.get(s.offerId)||offersByBank.get('rs-yettel'), bank=bankBy(o.bank);
  return {head:backHead(s.offerParent==='compare'?'Сравнение':'Поиск вкладов',s.offerParent==='compare'?'compare':'offers'),body:'<div class="detailhead"><div class="brandline">'+badge(bank)+bank.name+' · '+countries[bank.country]+'</div><h1>'+o.title+'</h1></div>'+(o.rate?'<div class="panel">'+field('Годовая ставка',o.rate+' %')+field('Срок',o.months+' месяцев')+field('Валюта',o.currency)+'</div>':'')+section('Условия')+'<p>'+o.conditions+'</p>'+section('Как открыть')+'<p>'+o.route+'</p><p class="hint">'+snapshotLabel+'. Проверьте тариф перед оформлением.</p><a class="action wide external" href="'+o.url+'" target="_blank" rel="noopener noreferrer">Перейти в банк</a>'};
}
function compare(s) {
  const products = s.comparison.map(id=>offersByBank.get(id));
  const values = (label,read) => '<tr><th scope="row">'+label+'</th>'+products.map(o=>'<td>'+read(o)+'</td>').join('')+'</tr>';
  return {head:backHead('Поиск вкладов','offers'),body:'<h1>Сравнение</h1><p class="sub">'+snapshotLabel+'</p><table class="comparison"><thead><tr><td></td>'+products.map(o=>'<th scope="col">'+badge(bankBy(o.bank))+bankBy(o.bank).name+'</th>').join('')+'</tr></thead><tbody>'+values('Вклад',o=>o.title)+values('Ставка в год',o=>o.rate?o.rate+' %':'Уточнить в банке')+values('Валюта',o=>o.currency||'Уточнить в банке')+values('Срок',o=>o.months?o.months+' месяцев':'Уточнить в банке')+values('Условия',o=>o.conditions)+values('Подробнее',o=>'<button class="offer-link" data-offer="'+o.bank+'">О вкладе</button>')+'</tbody></table>'};
}
Object.assign(views,{offers,offerDetail,compare});
boards.push(['Поиск',[['offers','Поиск по банкам','Название вклада, банк или валюта'],['compare','Сравнение двух вкладов','Сроки, ставки и ограничения',{comparison:['rs-yettel','rs-aik']}],['offerDetail','Карточка предложения','Оформление на официальной странице банка']]]);
document.addEventListener('input',event=>{
  if (!event.target.matches('[data-offer-query]')) return;
  const phone=event.target.closest('.phone'), s=states[Number(phone.dataset.index)];
  s.offerQuery=event.target.value;
  phone.querySelector('[data-offer-results]').innerHTML=offerResults(s);
});
document.addEventListener('click',event=>{
  const control=event.target.closest('[data-market],[data-offer],[data-pick],[data-reset-search]');
  if (!control) return;
  const i=Number(control.closest('.phone').dataset.index), s=states[i];
  if (control.hasAttribute('data-market')) s.market=control.dataset.market;
  else if (control.hasAttribute('data-reset-search')) {s.market=''; s.offerQuery=''}
  else if (control.dataset.pick) {
    const id=control.dataset.pick, selected=s.comparison||[];
    s.comparison=selected.includes(id)?selected.filter(x=>x!==id):[...selected,id].slice(0,2);
  } else {s.offerParent=s.view; s.offerId=control.dataset.offer; s.view='offerDetail'}
  render(i);
});
board(0);
