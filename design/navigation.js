// Мобильные корневые разделы из макетов. Единицы прототипа соответствуют dp при 1×.
const rootTabs=['home','calendar','offers','settings'];
const activeMotion=new WeakMap();
const reduced=()=>matchMedia('(prefers-reduced-motion: reduce)').matches;

function easeOut(progress){
  // LinearOutSlowInEasing = cubic-bezier(0, 0, .2, 1).
  const x=Math.max(0,Math.min(1,progress));let low=0,high=1;
  for(let i=0;i<12;i++){const t=(low+high)/2;if(.6*t*t+.4*t*t*t<x)low=t;else high=t}
  const t=(low+high)/2;return (3-2*t)*t*t;
}
function animateIndicator(bar,from,to){
  const slots=[...bar.querySelectorAll('button')],cx=i=>slots[i].offsetLeft+slots[i].offsetWidth/2;
  const start=cx(from),distance=cx(to)-start;
  const ink=document.createElementNS('http://www.w3.org/2000/svg','svg');
  ink.setAttribute('aria-hidden','true');ink.setAttribute('viewBox','0 0 '+bar.clientWidth+' 32');ink.classList.add('moving-indicator');
  const path=document.createElementNS(ink.namespaceURI,'path');ink.append(path);bar.prepend(ink);bar.classList.add('moving');
  const begin=performance.now();
  return new Promise(done=>{
    function frame(now){
      const t=now-begin,leading=start+distance*easeOut(t/230),trailing=start+distance*easeOut((t-24)/295);
      const stretch=Math.min(36,Math.abs(leading-trailing)), tailR=16*(1-.36*stretch/36),waistR=16*(1-.58*stretch/36);
      const left=-30-stretch/2+tailR,right=30+stretch/2-16,waist=left+(right-left)*.45;
      path.setAttribute('d',`M ${left} ${16+tailR} A ${tailR} ${tailR} 0 0 1 ${left} ${16-tailR} C ${waist} ${16-tailR} ${waist} ${16-waistR} ${right} 0 A 16 16 0 0 1 ${right} 32 C ${waist} ${16+waistR} ${waist} ${16+tailR} ${left} ${16+tailR} Z`);
      path.setAttribute('transform',`translate(${(leading+trailing)/2} 0) scale(${Math.sign(distance)} 1)`);
      if(t<319&&bar.isConnected)requestAnimationFrame(frame);else{ink.remove();bar.classList.remove('moving');done()}
    }
    frame(begin);
  });
}
async function selectRoot(phone,destination,direction=0){
  const bar=phone.querySelector('.nav');if(!bar||activeMotion.has(phone))return;
  const current=bar.querySelector('[aria-current="true"]').dataset.go;
  if(current===destination)return;
  const i=Number(phone.dataset.index),state=states[i],oldScroll=phone.querySelector('.screen-body').scrollTop;
  state.scroll??={};state.scroll[current]=oldScroll;
  activeMotion.set(phone,true);
  try{
    const move=!reduced(),pill=move?animateIndicator(bar,rootTabs.indexOf(current),rootTabs.indexOf(destination)):Promise.resolve();
    if(direction&&move){
      const outgoing=phone.querySelector('.screen-body').animate([{transform:'none',opacity:1},{transform:'translateX('+direction*18+'%)',opacity:.82}],{duration:90,easing:'cubic-bezier(.4,0,1,1)',fill:'forwards'});
      await outgoing.finished;
    }
    if(!phone.isConnected)return;
    state.view=destination;render(i);
    phone.querySelector('.nav').replaceWith(bar);
    for(const b of bar.querySelectorAll('button'))b.setAttribute('aria-current',String(b.dataset.go===destination));
    const content=phone.querySelector('.screen-body');content.scrollTop=state.scroll[destination]||0;
    const enter=direction&&move?content.animate([{transform:'translateX('+(-direction*26)+'%)',opacity:.74},{transform:'none',opacity:1}],{duration:180,easing:'cubic-bezier(0,0,.2,1)'}).finished:Promise.resolve();
    await Promise.all([pill,enter]);
  }finally{activeMotion.delete(phone)}
}
function installGestures(){
  let tracking;const suppressClicks=new WeakMap();
  document.addEventListener('pointerdown',e=>{
    if(tracking){tracking=null;return}
    const phone=e.target.closest('.phone');
    if(!phone||phone.contains(document.activeElement)&&document.activeElement.matches('input,select,textarea')||!phone.querySelector('.nav')||phone.clientWidth>=600||!e.isPrimary||e.button!==0||e.target.closest('input,select,textarea,.chips')||!e.target.closest('.screen-body,.nav'))return;
    const x=e.clientX-phone.getBoundingClientRect().left;
    if(x<20||x>=phone.clientWidth-20)return;
    tracking={phone,id:e.pointerId,x:e.clientX,y:e.clientY,direction:0};
  });
  document.addEventListener('pointermove',e=>{
    if(!tracking||e.pointerId!==tracking.id||tracking.direction)return;
    const dx=e.clientX-tracking.x,dy=e.clientY-tracking.y;
    if(Math.hypot(dx,dy)<8)return;
    if(Math.abs(dx)<=Math.abs(dy)){tracking=null;return}
    tracking.direction=Math.sign(dx);
  });
  document.addEventListener('pointercancel',()=>{tracking=null});
  document.addEventListener('pointerup',e=>{
    const g=tracking;tracking=null;if(!g||e.pointerId!==g.id||!g.direction)return;
    const dx=e.clientX-g.x;suppressClicks.set(g.phone,performance.now()+400);
    if(dx*g.direction<56)return;
    const tab=g.phone.querySelector('.nav [aria-current="true"]').dataset.go;
    const step=(getComputedStyle(g.phone).direction==='rtl'?1:-1)*g.direction;
    const next=rootTabs[rootTabs.indexOf(tab)+step];if(next)selectRoot(g.phone,next,g.direction);
  });
  document.addEventListener('click',e=>{
    const phone=e.target.closest('.phone');if(!phone)return;
    if((suppressClicks.get(phone)||0)>performance.now()){e.preventDefault();e.stopImmediatePropagation();return}
    const b=e.target.closest('.nav button');if(b){e.stopImmediatePropagation();selectRoot(phone,b.dataset.go)}
  },true);
}
installGestures();
