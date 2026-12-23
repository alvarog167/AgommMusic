// El otro aparato de un Jam, para las pruebas: habla igual que Jam.kt. También hace de servidor (como JamRoom en worker.js).
//   GET :8011/host?net=wifi|fuera        crea un Jam y devuelve el código       GET :8011/guest?net=…&code=…   entra en uno
//   GET :8011/log                         lo que ha comprobado cada uno          servidor: :8799 (o PORT)
const http=require("http"),net=require("net"),dgram=require("dgram"),crypto=require("crypto"),zlib=require("zlib"),{WebSocketServer,WebSocket}=require("ws");
const PORT=+process.env.PORT||8799, log=[], say=(x)=>{log.push(x);console.log(x)}, sleep=(ms)=>new Promise(r=>setTimeout(r,ms));

const rooms=new Map(),wss=new WebSocketServer({noServer:true});
http.createServer((q,r)=>r.writeHead(404).end()).on("upgrade",(req,sock,head)=>{
  const u=new URL(req.url,"http://x"),id=u.pathname.split("/").pop(),host=u.searchParams.get("r")==="host",no=(c)=>sock.end(`HTTP/1.1 ${c} no\r\nContent-Length: 0\r\nConnection: close\r\n\r\n`);
  if(!/^\/acc\/jam\/[0-9a-f]{32}$/.test(u.pathname)||!req.headers["x-agomm"]||!/^Bearer ./.test(req.headers.authorization||""))return no(401);
  let R=rooms.get(id); if(!R){if(!host)return no(404);rooms.set(id,R={host:new Set(),guest:new Set()})}
  wss.handleUpgrade(req,sock,head,(w)=>{const mine=host?R.host:R.guest,other=host?R.guest:R.host;mine.add(w);
    w.on("message",(m)=>other.forEach(x=>x.send(m.toString())));
    w.on("close",(c)=>{mine.delete(w);if(host)say("servidor: el anfitrión cierra con "+c);if(host&&c===4001){rooms.delete(id);[...R.host,...R.guest].forEach(x=>x.close(4001))}})});
}).listen(PORT);

const hex=(b)=>b.toString("hex"),hash=(t)=>crypto.createHash("sha256").update("agomm-relay-key:"+t).digest();
const keys=(code)=>{const k=crypto.pbkdf2Sync(code,"agomm-jam-v1",60000,48,"sha1");return{token:hex(k.subarray(0,32)),room:hex(k.subarray(32))}};
const seal=(t,o)=>{const iv=crypto.randomBytes(12),c=crypto.createCipheriv("aes-256-gcm",hash(t),iv);return"A1:"+Buffer.concat([iv,c.update(zlib.gzipSync(JSON.stringify(o))),c.final(),c.getAuthTag()]).toString("base64")};
const open=(t,s)=>{try{const b=Buffer.from(s.slice(3),"base64"),d=crypto.createDecipheriv("aes-256-gcm",hash(t),b.subarray(0,12));d.setAuthTag(b.subarray(-16));return JSON.parse(zlib.gunzipSync(Buffer.concat([d.update(b.subarray(12,-16)),d.final()])))}catch{return null}};
const lines=(s,f)=>{let b="";s.setEncoding("utf8");s.on("data",(d)=>{b+=d;for(let i;(i=b.indexOf("\n"))>=0;b=b.slice(i+1))f(b.slice(0,i))});s.on("error",()=>{})};
const song=(i)=>({id:"prueba0000"+i,t:`Canción ${i} ñ`,a:"Artista "+i,th:`https://i.ytimg.com/vi/prueba0000${i}/hqdefault.jpg`});
const HEAD={"x-agomm":"1.a",authorization:"Bearer x"};
const checker=(who)=>{let bad=0;const f=async(name,ok,limit=9000)=>{const end=Date.now()+limit;while(!ok()&&Date.now()<end)await sleep(40);if(!ok())bad++;say(`${who} ${ok()?"OK  ":"MAL "}${name}`)};f.end=()=>say(`${who} TOTAL ${bad?bad+" MAL":"TODO BIEN"}`);return f};

async function guest(way,code){
  const {token,room}=keys(code),me=hex(crypto.randomBytes(8)),ok=checker("invitado/"+way);let R=null,over=false,send=()=>{},stop=()=>{};
  const got=(t)=>{const o=open(token,t);if(!o)return say("mensaje ilegible");if(o.end)over=true;if(o.s)R=o.s};
  if(way==="wifi"){
    const port=await new Promise((res)=>{const d=dgram.createSocket("udp4");let n=0;const go=()=>{if(++n>20){clearInterval(t);d.close();return res(0)}d.send(`AGJAM? ${room}`,47113,"127.0.0.1")};const t=setInterval(go,400);go();d.on("error",()=>{});d.on("message",(m)=>{const w=m.toString().split(" ");if(w[0]==="AGJAM!"&&w[1]===room){clearInterval(t);d.close();res(+w[2])}})});
    if(!port){say("invitado/wifi MAL no contesta nadie");return ok.end()}
    // Uno que no sabe la clave no debe enterarse de nada
    const spy=net.connect(port,"127.0.0.1");let leak=0;spy.on("data",()=>leak++).on("error",()=>{});spy.write("hola\n");
    const s=net.connect(port,"127.0.0.1");lines(s,got);send=(o)=>s.write(seal(token,o)+"\n");stop=()=>s.end();
    setTimeout(()=>{say(`invitado/wifi ${leak?"MAL ":"OK  "}un extraño no ve nada`);spy.destroy()},1500);
  }else{const w=new WebSocket(`ws://127.0.0.1:${PORT}/acc/jam/${room}?r=guest`,{headers:HEAD});w.on("message",(m)=>got(m.toString()));w.on("error",(e)=>say("invitado/fuera "+e.message));w.on("close",(c)=>say("invitado/fuera cierre "+c));await new Promise(r=>w.on("open",r));send=(o)=>w.send(seal(token,o))}
  const act=(c,x={})=>send({c,m:me,n:"Beto",...x});act("hi");const beat=setInterval(()=>act("hi"),15000);
  await ok("ve la lista y lo que suena",()=>R?.h==="Ana"&&R.it.length===2&&R.now?.id===song(9).id&&R.p===true&&R.mem.length===2);
  act("add",{s:song(3)});act("vote",{id:song(2).id,on:true});
  await ok("la votada va primera",()=>R?.it[0]?.s.id===song(2).id&&R.it[0].v.length===2&&R.it.some(i=>i.s.id===song(3).id&&i.bn==="Beto"));
  // Una playlist: la 1 ya está, y las nuevas entran sin votos, detrás de las que ha puesto alguien
  act("list",{l:[song(1),song(4),song(5)]});
  await ok("carga una playlist",()=>R?.l===1&&R.it.length===5&&R.it.slice(3).map(i=>i.s.id).join()===[song(4).id,song(5).id].join()&&R.it.slice(3).every(i=>!i.v.length&&i.bn==="Beto"));
  act("remove",{id:song(4).id});act("remove",{id:song(5).id});
  await ok("ve el cambio de canción",()=>R?.now?.id===song(2).id);
  act("remove",{id:song(3).id});act("remove",{id:song(1).id}); // la 1 es de Ana: no debe hacerle caso
  await ok("quita la suya y no la de otro",()=>R?.it.length===1&&R.it[0].s.id===song(1).id);
  await ok("se entera de que termina",()=>over,14000);clearInterval(beat);stop();ok.end();
}

async function host(way){
  const code=[...crypto.randomBytes(8)].map(b=>"ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[b%32]).join(""),{token,room}=keys(code),ok=checker("anfitrion/"+way),out=new Set();
  const A="aaaaaaaaaaaaaaaa",mem=new Map([[A,"Ana"]]);let it=[{s:song(1),b:A,bn:"Ana",v:[A],at:1},{s:song(2),b:A,bn:"Ana",v:[A],at:2}],now=song(9),gone=false,close=[];
  let listed=false;const tell=(o)=>out.forEach(f=>f(seal(token,o))),pub=()=>{it.sort((a,b)=>b.v.length-a.v.length||a.at-b.at);tell({s:{h:"Ana",p:true,l:1,now,mem:[...mem].map(([i,n])=>({i,n})),it}})};
  const got=(t)=>{const o=open(token,t);if(!o)return say("mensaje ilegible");if(o.c==="bye"){mem.delete(o.m);gone=true}else mem.set(o.m,o.n);const i=it.find(x=>x.s.id===o.id);
    if(o.c==="list"){listed=o.l.length===2;o.l.filter(s=>!it.some(x=>x.s.id===s.id)).forEach((s,k)=>it.push({s,b:o.m,bn:o.n,v:[],at:Date.now()+k}))}
    if(o.c==="add")it.push({s:o.s,b:o.m,bn:o.n,v:[o.m],at:Date.now()});if(o.c==="vote"&&i)i.v=o.on===false?i.v.filter(x=>x!==o.m):[...new Set([...i.v,o.m])];if(o.c==="remove"&&i&&i.b===o.m)it=it.filter(x=>x!==i);pub()};
  if(way==="wifi"){const srv=net.createServer((c)=>{const f=(t)=>c.write(t+"\n");out.add(f);c.on("close",()=>out.delete(f));lines(c,got)});await new Promise(r=>srv.listen(0,r));
    const d=dgram.createSocket({type:"udp4",reuseAddr:true});d.on("error",(e)=>say("udp "+e.code));d.on("message",(m,f)=>{if(m.toString()===`AGJAM? ${room}`)d.send(`AGJAM! ${room} ${srv.address().port}`,f.port,f.address)});await new Promise(r=>d.bind(47113,r));close=[()=>srv.close(),()=>d.close()]}
  else{const w=new WebSocket(`ws://127.0.0.1:${PORT}/acc/jam/${room}?r=host`,{headers:HEAD});w.on("message",(m)=>got(m.toString()));await new Promise(r=>w.on("open",r));out.add((t)=>w.send(t));close=[()=>w.close(4001)]}
  (async()=>{
    await ok("entra el invitado",()=>[...mem.values()].includes("Beto"),20000);
    await ok("llega su canción y su voto",()=>it.some(i=>i.s.id===song(3).id&&i.bn==="Beto"&&i.s.t===song(3).t)&&it[0].s.id===song(2).id&&it[0].v.length===2);
    await ok("llega su playlist, sin la que ya estaba",()=>listed);await ok("y la quita",()=>it.length===3);
    await sleep(1500);it=it.filter(i=>i.s.id!==song(2).id);now=song(2);pub();
    await ok("quita la suya y no la de otro",()=>it.length===1&&it[0].s.id===song(1).id);
    await sleep(800);tell({end:1});await sleep(400);close.forEach(f=>f());ok.end();
  })();
  return code;
}

http.createServer(async(q,r)=>{const u=new URL(q.url,"http://x"),w=u.searchParams.get("net");
  if(u.pathname==="/host")return r.end(await host(w));if(u.pathname==="/guest"){guest(w,u.searchParams.get("code"));return r.end("ok")}r.end(log.join("\n"))}).listen(8011);
