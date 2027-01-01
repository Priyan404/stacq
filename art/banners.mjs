import fs from 'fs';import zlib from 'zlib';import {Worker,isMainThread,workerData,parentPort} from 'worker_threads';import {fileURLToPath} from 'url';
const lin=h=>[1,3,5].map(i=>Math.pow(parseInt(h.substr(i,2),16)/255,2.2));
const rot=(ax,ay,az)=>{const[cx,sx,cy,sy,cz,sz]=[Math.cos(ax),Math.sin(ax),Math.cos(ay),Math.sin(ay),Math.cos(az),Math.sin(az)];
 const mul=(A,B)=>A.map((r,i)=>B[0].map((_,j)=>r.reduce((s,_,k)=>s+A[i][k]*B[k][j],0)));
 return mul(mul([[cz,-sz,0],[sz,cz,0],[0,0,1]],[[cy,0,sy],[0,1,0],[-sy,0,cy]]),[[1,0,0],[0,cx,-sx],[0,sx,cx]])};
const H=Math.hypot,mx=Math.max,mn=Math.min,ab=Math.abs;
// a pill seen from the front, rounded all over
const box=(x,y,z,a,b,c,r)=>{const X=ab(x)-a+r,Y=ab(y)-b+r,Z=ab(z)-c+r;return H(mx(X,0),mx(Y,0),mx(Z,0))+mn(mx(X,Y,Z),0)-r};
const pill=(x,y,z,l,r,t,e)=>{const dx=mx(ab(x)-l,0);const d=H(dx,y)-r+e,w=ab(z)-t+e;return mn(mx(d,w),0)+H(mx(d,0),mx(w,0))-e};
const S={
 welcome:{bg:'#E0380E',mats:['#FFFFFF','#FFC9B4'],at:[1.40,.0,0],r:rot(-.34,-.52,.10),map:(x,y,z)=>[pill(x-.42,y-.56,z-.10,.56,.46,.34,.15),pill(x+.42,y+.56,z+.10,.56,.46,.34,.15)]},
 progress:{k:.90,bg:'#131316',mats:['#FFB20A','#FFB20A'],at:[1.36,-.06,0],r:rot(.42,-.62,.0),map:(x,y,z)=>{let d=9;[.62,1.02,1.5,2.05].forEach((h,i)=>{d=mn(d,box(x-(i-1.5)*.66,y+1.05-h/2,z,.25,h/2,.25,.13))});return[d,9]}},
 find:{bg:'#D4D4DB',mats:['#0B0B0D','#F1441A'],at:[1.42,.14,0],r:rot(-.30,-.50,.0),map:(x,y,z)=>{const a=x+.22,b=y-.26;const q=H(a,b)-.80;const ring=H(q,z*.82)-.175;const u=(a-b)*.7071,v=(a+b)*.7071;const h=pill(u-1.62,v,z,.46,.225,.225,.2);const n=pill(u-1.06,v,z,.16,.11,.11,.1);return[mn(ring,n),h]}},
 paper:{bg:'#1546E6',mats:['#FFFFFF','#FFFFFF'],at:[0,0,0],r:rot(0,0,0),map:()=>[9,9]},
 notes:{bg:'#0A7048',mats:['#FFFFFF','#FFFFFF'],at:[0,0,0],r:rot(0,0,0),map:()=>[9,9]},
 // Cut out, to lie on a real page: [view] is half the width and height shown, [on] where the page is that catches the shadow.
 clip:{view:[1.5,1],bg:'#8FA6EE',mats:['#FFB20A','#FFB20A'],at:[0,0,0],r:rot(.16,-.16,0),on:(x,y)=>y<-.12?ss(-.98,-.62,y):0,map:(x,y,z)=>{const e=.10,w=ab(z-.15)-.17+e;const ext=d=>mn(mx(d+e,w),0)+H(mx(d+e,0),mx(w,0))-e;const X=mx(ab(x)-1.08+.20,0),Y=mx(ab(y+.28)-.24+.20,0);const bar=H(X,Y)-.20,top=H(x,(y-.16)*1.0)-.46;const k=.26,h=mx(k-ab(bar-top),0)/k;const two=mn(bar,top)-h*h*k*.25;return[ext(mx(two,.19-H(x,y-.22))),9]}},
 rings:{view:[.62,4.0],bg:'#CFE3D8',mats:['#15151A','#0B0B0D'],at:[0,0,0],r:rot(0,0,0),on:(x,y)=>x>-.02,map:(x,y,z)=>{const n=mx(-4,mn(3,Math.round(y-.5)));const Y=y-.5-n;const one=o=>{const v=Y-o+x*.13;const q=H(x,z)-.36;return mx(H(q,v)-.062,mn(x-.0,-z-.02))};const hole=mx(H(x-.34,Y+.045)-.135,ab(z)-.012);return[mn(one(.065),one(-.065)),hole]}},
 share:{bg:'#64101B',mats:['#FFB20A','#FFB20A'],at:[1.50,.02,0],r:rot(-.36,-.56,.16),map:(x,y,z)=>{const a=pill(x,y,z,.80,.36,.36,.17),b=pill(y,x,z,.80,.36,.36,.17);const k=.10,h=mx(k-ab(a-b),0)/k;return[mn(a,b)-h*h*k*.25,9]}},
};
const ss=(a,b,x)=>{x=mn(1,mx(0,(x-a)/(b-a)));return x*x*(3-2*x)};
function render(name,W,HH,AA,y0,y1){
 const cut=!!S[name].view,Z=cut?4:3;
 const s=S[name],B=lin(s.bg),M=s.mats.map(lin),R=s.r,[ox,oy,oz]=s.at,Q=1/(s.k||1);
 const map=(x,y,z)=>{x=(x-ox)*Q;y=(y-oy)*Q;z=(z-oz)*Q;const a=R[0][0]*x+R[1][0]*y+R[2][0]*z,b=R[0][1]*x+R[1][1]*y+R[2][1]*z,c=R[0][2]*x+R[1][2]*y+R[2][2]*z;const d=s.map(a,b,c);return[d[0]/Q,d[1]/Q]};
 const D=(x,y,z)=>{const d=map(x,y,z);return mn(d[0],d[1])};
 const Ln=H(-.55,.85,.9),L=[-.55/Ln,.85/Ln,.9/Ln];const back=-1.75;
 const shadow=(x,y,z,k)=>{let t=.05,r=1;for(let i=0;i<90;i++){const d=D(x+L[0]*t,y+L[1]*t,z+L[2]*t);r=mn(r,.5+.5*d/(k*t));if(r<0)break;t+=mx(.03,mn(d*.5,.09));if(t>6)break}r=mx(r,0);return r*r*(3-2*r)};
 const blot=(px,py)=>{ // the wall: a wide pool of light, and the soft shadow of the thing
  const pool=.80+.34*Math.exp(-((px-.6)**2/9+(py-.9)**2/4.5));
  return pool};
 const env=(x,y,z)=>{ // a studio: a big soft box above, a strip at the side, the wall's colour all round
  const up=.5+.5*y;const key=ss(.30,.62,y)*ss(-.95,-.55,x)*(1-ss(.25,.62,x))*ss(-.35,.1,z);const strip=ss(.62,.80,x)*(1-ss(.90,.99,x))*ss(-.55,-.2,y)*(1-ss(.35,.7,y))*ss(-.3,.1,z);
  return[0,1,2].map(i=>B[i]*(.35+.5*up)+.10*up+key*3.0+strip*1.5)};
 const out=new Float32Array((y1-y0)*W*Z);const asp=W/HH,vh=1.92;
 for(let j=y0;j<y1;j++)for(let i=0;i<W;i++){let C=[0,0,0],O=0;
  for(let a=0;a<AA;a++)for(let b=0;b<AA;b++){
   const px=((i+(a+.5)/AA)/W*2-1)*(cut?s.view[0]:vh*asp*.84),py=-((j+(b+.5)/AA)/HH*2-1)*(cut?s.view[1]:vh*.84);
   // a long lens from the front
   const E=cut?[px,py+.9,9]:[px*.55+.3,py*.55,9];let d=[px-E[0],py-E[1],-9];const n=H(...d);d=d.map(v=>v/n);
   let t=5.5,hit=-1,m=0;for(let k=0;k<90;k++){const q=map(E[0]+d[0]*t,E[1]+d[1]*t,E[2]+d[2]*t);const v=mn(q[0],q[1]);if(v<.0012){hit=t;m=q[0]<q[1]?0:1;break}t+=v*.92;if(t>13)break}
   let c;
   if(hit<0&&cut){const k=s.on(px,py)?(1-shadow(px,py,0,.10))*.42:0;O+=k;c=[0,0,0]}
   else if(hit<0){const w=(back-E[2])/d[2],x=E[0]+d[0]*w,y=E[1]+d[1]*w;const sh=x>-1.9?shadow(x,y,back,.34):1;const near=x>-1?mn(1,mx(0,D(x,y,back+.2)/1.5)):1;const k=blot(x,y)*(.34+.66*sh)*(.82+.18*near);c=B.map((v,q)=>v*k+ (q===0?0.0:0)+.0025*k)}
   else{const x=E[0]+d[0]*hit,y=E[1]+d[1]*hit,z=E[2]+d[2]*hit,e=.0015;let N=[D(x+e,y,z)-D(x-e,y,z),D(x,y+e,z)-D(x,y-e,z),D(x,y,z+e)-D(x,y,z-e)];const l=H(...N);N=N.map(v=>v/l);
    const dn=d[0]*N[0]+d[1]*N[1]+d[2]*N[2],r=d.map((v,q)=>v-2*dn*N[q]);const nv=mx(0,-dn),F=.045+.955*Math.pow(1-nv,5);
    const ndl=mx(0,N[0]*L[0]+N[1]*L[1]+N[2]*L[2]),sh=ndl>0?shadow(x+N[0]*.02,y+N[1]*.02,z+N[2]*.02,.16):0;
    let ao=0;for(let k=1;k<=4;k++)ao+=(k*.11-D(x+N[0]*k*.11,y+N[1]*k*.11,z+N[2]*k*.11))/Math.pow(1.7,k);ao=mx(.15,1-1.5*ao);
    const wrap=.5+.5*N[1],A=M[m];const eR=env(...r);
    let occ=1;{let u=.06;for(let k=0;k<14;k++){const q=D(x+r[0]*u,y+r[1]*u,z+r[2]*u);occ=mn(occ,4*q/u+.1);u+=mx(.05,q);if(u>3)break}occ=mx(.12,mn(1,occ))}
    c=A.map((v,q)=>v*(ndl*sh*.92+ao*(.20+.30*wrap)+ao*B[q]*.30*(1-wrap))+eR[q]*F*occ*(.45+.55*ao));
   }
   if(hit>=0)O+=1;
   for(let q=0;q<3;q++)C[q]+=c[q]}
  const o=((j-y0)*W+i)*Z;for(let q=0;q<3;q++)out[o+q]=C[q]/(cut?mx(O,1e-4):AA*AA);if(cut)out[o+3]=O/(AA*AA)}
 return out}
if(!isMainThread){const[n,W,Hh,A,a,b]=workerData;parentPort.postMessage(render(n,W,Hh,A,a,b))}
else{const[W,Hh,AA,...names]=[+process.argv[2],+process.argv[3],+process.argv[4],...process.argv.slice(5)];
 const T=[...Array(256)].map((_,n)=>{let c=n;for(let k=0;k<8;k++)c=c&1?0xedb88320^(c>>>1):c>>>1;return c>>>0}),crc=b=>{let c=~0;for(const x of b)c=T[(c^x)&255]^(c>>>8);return ~c>>>0},ch=(t,d)=>{const l=Buffer.alloc(4);l.writeUInt32BE(d.length);const b=Buffer.concat([Buffer.from(t),d]),e=Buffer.alloc(4);e.writeUInt32BE(crc(b));return Buffer.concat([l,b,e])};
 for(const n of names.length?names:Object.keys(S)){const P=10,parts=await Promise.all([...Array(P)].map((_,k)=>new Promise((ok,no)=>{const w=new Worker(fileURLToPath(import.meta.url),{workerData:[n,W,Hh,AA,Math.floor(Hh*k/P),Math.floor(Hh*(k+1)/P)]});w.on('message',ok);w.on('error',no)})));
  const Z=S[n].view?4:3,raw=Buffer.alloc(Hh*(W*Z+1));let j=0;for(const p of parts)for(let y=0;y<p.length/(W*Z);y++,j++){raw[j*(W*Z+1)]=0;for(let i=0;i<W*Z;i++){let v=p[y*W*Z+i];if(Z===4&&i%4===3){raw[j*(W*Z+1)+1+i]=Math.round(mn(1,v)*255);continue}v=v>.75?.75+.25*(1-Math.exp(-(v-.75)/.25)):v;raw[j*(W*Z+1)+1+i]=mn(255,mx(0,Math.pow(v,1/2.2)*255+Math.random()-.5))}}
  const h=Buffer.alloc(13);h.writeUInt32BE(W,0);h.writeUInt32BE(Hh,4);h[8]=8;h[9]=Z===4?6:2;fs.writeFileSync(n+'.png',Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),ch('IHDR',h),ch('IDAT',zlib.deflateSync(raw)),ch('IEND',Buffer.alloc(0))]))}}
