/* Beatify generative cover art - Nothing-style pixel/dot compositions */
(function(){
  const cache = new Map();
  function hash(str){
    let h = 2166136261;
    for (let i=0;i<str.length;i++){ h ^= str.charCodeAt(i); h = Math.imul(h,16777619); }
    return h >>> 0;
  }
  function rng(seed){ let s = seed || 1; return () => { s = Math.imul(s ^ (s>>>15), s|1); s ^= s + Math.imul(s ^ (s>>>7), s|61); return ((s ^ (s>>>14))>>>0)/4294967296; }; }

  function drawDotField(ctx,w,h,r,red){
    const gap = 16;
    for(let y=gap;y<h;y+=gap){
      for(let x=gap;x<w;x+=gap){
        const v = r();
        if (v < 0.16) continue;
        const d = 1.5 + v*2.5;
        ctx.fillStyle = red && v > 0.965 ? '#FF2D2D' : `rgba(255,255,255,${0.10+v*0.35})`;
        ctx.beginPath(); ctx.arc(x,y,d/1.6,0,7); ctx.fill();
      }
    }
  }
  function drawBeam(ctx,w,h,r){
    const y = h*0.35 + r()*h*0.3;
    const g = ctx.createLinearGradient(0,0,w,0);
    g.addColorStop(0,'rgba(255,45,45,0)'); g.addColorStop(0.5,'rgba(255,45,45,0.95)'); g.addColorStop(1,'rgba(255,45,45,0)');
    ctx.strokeStyle = g; ctx.lineWidth = 2.2;
    ctx.beginPath(); ctx.moveTo(0,y); ctx.lineTo(w,y + (r()-0.5)*60); ctx.stroke();
  }
  function drawCube(ctx,cx,cy,s,red){
    ctx.strokeStyle = 'rgba(255,255,255,0.85)'; ctx.lineWidth = 2;
    const o = s*0.35;
    ctx.strokeRect(cx-s/2, cy-s/2, s, s);
    ctx.strokeRect(cx-s/2+o, cy-s/2-o, s, s);
    ctx.beginPath();
    ctx.moveTo(cx-s/2,cy-s/2); ctx.lineTo(cx-s/2+o,cy-s/2-o);
    ctx.moveTo(cx+s/2,cy-s/2); ctx.lineTo(cx+s/2+o,cy+s/2-o);
    ctx.moveTo(cx-s/2,cy+s/2); ctx.lineTo(cx-s/2+o,cy+s/2-o);
    ctx.moveTo(cx+s/2,cy+s/2); ctx.lineTo(cx+s/2+o,cy+s/2-o);
    ctx.stroke();
    ctx.strokeStyle = 'rgba(255,255,255,0.22)'; ctx.lineWidth = 1;
    ctx.strokeRect(cx-s/2+o/2, cy-s/2-o/2, s, s);
  }
  function drawRings(ctx,w,h,r,red){
    const cx=w/2, cy=h/2;
    for(let rad=20; rad<w*0.7; rad+=14){
      const n = Math.floor(rad*0.55);
      for(let i=0;i<n;i++){
        if (r()<0.35) continue;
        const a = (i/n)*Math.PI*2;
        const x = cx+Math.cos(a)*rad, y = cy+Math.sin(a)*rad;
        ctx.fillStyle = red && r()>0.94 ? '#FF2D2D' : `rgba(255,255,255,${0.12+r()*0.4})`;
        ctx.beginPath(); ctx.arc(x,y,1.6,0,7); ctx.fill();
      }
    }
  }
  function drawWaves(ctx,w,h,r,red){
    const rows = 26, gap = h/(rows+2);
    for(let row=1; row<=rows; row++){
      const y = row*gap; const ph = r()*7; const amp = 8+r()*26;
      for(let x=10;x<w-10;x+=9){
        const yy = y + Math.sin(x*0.02+ph)*amp;
        const v = r();
        ctx.fillStyle = red && v>0.965 ? '#FF2D2D' : `rgba(255,255,255,${0.08+v*0.30})`;
        ctx.beginPath(); ctx.arc(x,yy,1.5,0,7); ctx.fill();
      }
    }
  }

  window.beatifyArt = function(seedStr, size){
    size = size || 400;
    const key = seedStr + '|' + size;
    if (cache.has(key)) return cache.get(key);
    const cv = document.createElement('canvas'); cv.width = cv.height = size;
    const ctx = cv.getContext('2d');
    const r = rng(hash(seedStr));
    const variant = hash(seedStr) % 4;
    ctx.fillStyle = '#050505'; ctx.fillRect(0,0,size,size);
    const vg = ctx.createRadialGradient(size/2,size/2,size*0.1,size/2,size/2,size*0.75);
    vg.addColorStop(0,'rgba(255,255,255,0.05)'); vg.addColorStop(1,'rgba(0,0,0,0)');
    ctx.fillStyle = vg; ctx.fillRect(0,0,size,size);
    if (variant===0){ drawDotField(ctx,size,size,r,true); drawBeam(ctx,size,size,r); }
    else if (variant===1){ drawRings(ctx,size,size,r,true); }
    else if (variant===2){ drawDotField(ctx,size,size,rng(hash(seedStr)+7),false); drawCube(ctx,size/2,size/2,size*0.34,true); drawBeam(ctx,size,size,rng(hash(seedStr)+13)); }
    else { drawWaves(ctx,size,size,r,true); }
    const url = cv.toDataURL('image/png');
    cache.set(key,url);
    return url;
  };
})();
