// Те же интервалы и smoothPhase, что в StartupBanner.kt MJ Watch.
function playStartup(phone) {
  phone.querySelector('.overlay')?.remove();
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  const overlay = document.createElement('div');
  overlay.className = 'overlay';
  overlay.setAttribute('aria-hidden','true');
  const notes = `<g id="back-note"><rect x="36" y="23" width="46" height="31" rx="6" transform="rotate(14 59 38.5)" fill="url(#back-ink)"/></g>
    <g id="front-note" transform="rotate(-10 51 51)"><rect x="23" y="34" width="56" height="35" rx="7" fill="url(#front-ink)"/><path d="M30 46v-3q0-3 3-3h5m26 23h5q3 0 3-3v-3" fill="none" stroke="#e6f3ff" stroke-width="2.3" stroke-linecap="round"/><ellipse cx="51" cy="51.5" rx="8" ry="10" fill="#f5f9ff"/><path d="M53 45l-4 13" stroke="#668ff3" stroke-width="2.7" stroke-linecap="round"/></g>`;
  overlay.innerHTML=`<svg viewBox="0 0 288 288" preserveAspectRatio="xMidYMid meet">
    <defs><linearGradient id="back-ink" x2="1" y2="1"><stop stop-color="#9ce6ff"/><stop offset="1" stop-color="#357fed"/></linearGradient><linearGradient id="front-ink" x2=".8" y2="1"><stop stop-color="#a9caff"/><stop offset=".6" stop-color="#6d9eff"/><stop offset="1" stop-color="#4d71df"/></linearGradient><radialGradient id="aura"><stop stop-color="#699eff" stop-opacity=".6"/><stop offset="1" stop-color="#699eff" stop-opacity="0"/></radialGradient><linearGradient id="pass"><stop stop-color="#82adff" stop-opacity="0"/><stop offset=".56" stop-color="#91e2ff" stop-opacity=".2"/><stop offset="1" stop-color="#91e2ff" stop-opacity="0"/></linearGradient>${notes}</defs>
    <g data-orbit fill="none"><circle cx="144" cy="105" r="126" fill="url(#aura)"/><g data-arcs stroke-linecap="round"><circle cx="144" cy="105" r="77" stroke="#81b2ff" stroke-dasharray="53 431"/><circle cx="144" cy="105" r="73" stroke="#a4e3ff" stroke-dasharray="53 406" transform="rotate(178 144 105)"/></g><g data-dots>${Array.from({length:9},()=>'<circle r="1.2" fill="#abd5ff"/>').join('')}</g></g>
    <g data-identity><g transform="translate(144 105) scale(2.13) translate(-54 -49)"><g data-native><use href="#back-note"/><use href="#front-note"/></g><g data-rear><use href="#back-note"/></g><g data-front><use href="#front-note"/></g></g>
    <path stroke="#b1bac8" stroke-width="2.7" transform="translate(144 165) scale(2.12) translate(-54 -80)" fill="none" stroke-linecap="round" stroke-linejoin="round" d="M46 84l2-7 3 4 4-4-1 7m8-7-1 4q-1 4-4 3"/><text x="144" y="202" fill="#f4f4fa" text-anchor="middle" font-family="Roboto,Arial,sans-serif" font-size="19" font-weight="700">MJ Bank</text></g>
    <rect data-pass x="-80" y="-300" width="140" height="900" fill="url(#pass)"/></svg>`;
  phone.appendChild(overlay);
  const node = k => overlay.querySelector('[data-'+k+']');
  const phase = (t,a,b) => {const x=Math.max(0,Math.min(1,(t-a)/(b-a)));return x*x*(3-2*x)};
  const start=performance.now();
  function frame(now){
    if(!overlay.isConnected)return;
    const t=now-start, r=phase(t,700,1100), rot=phase(t,80,540);
    overlay.style.background='rgba(30,34,45,'+Math.min(1,(1-r)/.68)+')';
    node('identity').style.opacity=1-phase(r,.035,.35);
    node('native').style.opacity=1-phase(t,0,150);
    for(const [key,a,b,x,y,angle] of [['rear',206,540,14,-5.5,15],['front',180,508,-15,5.8,-13]]){
      const f=phase(t,a,b), q=1-f,zoom=1+.04*phase(t,410,540)*(1-phase(t,540,700));
      node(key).style.opacity=Math.min(1,1.35*f);
      node(key).setAttribute('transform',`translate(${x*q+54} ${y*q+49}) rotate(${angle*q}) scale(${zoom}) translate(-54 -49)`);
    }
    node('orbit').style.opacity=phase(t,0,180)*(.73-.32*phase(t,540,700))*(1-r);
    node('arcs').setAttribute('transform','rotate('+(158+117*rot)+' 144 105)');
    [...node('dots').children].forEach((dot,i)=>{const a=(29+i*40+54*rot)*Math.PI/180,k=77*(1.47+.13*(i%3)-.86*rot);dot.setAttribute('cx',144+Math.cos(a)*k);dot.setAttribute('cy',105+Math.sin(a)*k);dot.style.opacity=phase(t-i%3*24,20,160)*(1-phase(t-i%3*24,325,540))});
    node('pass').style.opacity=Math.sin(Math.PI*phase(r,0,.78));
    node('pass').setAttribute('transform','translate('+(-100+490*phase(r,0,.78))+' 0) rotate(-23 0 144)');
    if(t<1100)requestAnimationFrame(frame);else overlay.remove();
  }
  frame(start);
}
