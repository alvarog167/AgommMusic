// Un Chromecast de mentira para las pruebas: contesta como los de verdad y apunta lo que le llega (se lee en :8010/log).
const tls=require("tls"),fs=require("fs"),http=require("http"),path=require("path");
const log=[],say=(...a)=>{log.push(a.join(" "));console.log(...a)}, str=(f,s)=>{const b=Buffer.from(s);return Buffer.concat([Buffer.from([f<<3|2]),vi(b.length),b])};
function vi(n){const o=[];while(n>127){o.push(n&127|128);n>>>=7}o.push(n);return Buffer.from(o)}
const START=+process.env.LATE||900;
tls.createServer({key:fs.readFileSync(path.join(__dirname,"k.pem")),cert:fs.readFileSync(path.join(__dirname,"c.pem"))},s=>{
  let buf=Buffer.alloc(0),running=false,vol=.4,m=null,sid=0;
  const send=(ns,o,from="receiver-0")=>{const b=Buffer.concat([Buffer.from([8,0]),str(2,from),str(3,"sender-0"),str(4,ns),Buffer.from([40,0]),str(6,JSON.stringify(o))]);const h=Buffer.alloc(4);h.writeUInt32BE(b.length);s.write(Buffer.concat([h,b]))};
  const rs=id=>send("urn:x-cast:com.google.cast.receiver",{type:"RECEIVER_STATUS",requestId:id,status:{volume:{level:vol},applications:running?[{appId:"CC1AD845",sessionId:"ses",transportId:"web-1"}]:[]}});
  const pos=()=>m?m.at+(m.state=="PLAYING"?(Date.now()-m.t)/1000:0):0;
  const ms=(id=0,idle)=>send("urn:x-cast:com.google.cast.media",{type:"MEDIA_STATUS",requestId:id,status:m?[{mediaSessionId:sid,playerState:idle?"IDLE":m.state,idleReason:idle,currentTime:pos(),media:{contentId:m.url,customData:m.data}}]:[]},"web-1");
  const go=x=>{m.at=pos();m.t=Date.now();m.state=x};
  s.on("error",()=>{});
  s.on("data",d=>{buf=Buffer.concat([buf,d]);while(buf.length>=4&&buf.length>=4+buf.readUInt32BE(0)){const n=buf.readUInt32BE(0),b=buf.subarray(4,4+n);buf=buf.subarray(4+n);
    let i=0,f={};const num=()=>{let r=0,k=0,c;do{c=b[i++];r|=(c&127)<<k;k+=7}while(c&128);return r};while(i<b.length){const t=num();if((t&7)==2){const l=num();f[t>>3]=b.subarray(i,i+l).toString();i+=l}else num()}
    const o=JSON.parse(f[6]);
    if(o.type=="PING"){send("urn:x-cast:com.google.cast.tp.heartbeat",{type:"PONG"});continue}
    if(o.type=="LAUNCH"){setTimeout(()=>{running=true;rs(o.requestId)},300);say("ABRE",o.appId)}
    else if(o.type=="SET_VOLUME"){vol=o.volume.level;say("VOLUMEN",vol.toFixed(2));rs(o.requestId)}
    else if(o.type=="STOP"){running=false;say("CIERRA");rs(o.requestId)}
    else if(o.type=="LOAD"){sid++;const me=m={state:"BUFFERING",at:o.currentTime,t:Date.now(),url:o.media.contentId,data:o.media.customData};
      say("CARGA",o.media.customData.id,o.media.contentType,"|",o.media.metadata.title,"|",o.media.metadata.artist,"| en",o.currentTime.toFixed(1),"| suena",o.autoplay);ms(o.requestId);
      const u=(process.env.VIA&&!o.media.contentId.includes("google"))?process.env.VIA+new URL(o.media.contentId).pathname:o.media.contentId;
      if(process.env.CORTA&&!u.includes("google")){return}
      (u.startsWith("https")?require("https"):http).get(u,{headers:{Range:"bytes=1000-"}},r=>{let t=0,h=null;r.on("data",x=>{h=h||x;t+=x.length});r.on("end",()=>say("AUDIO",r.statusCode,r.headers["content-type"],r.headers["content-range"],t,"bytes",+r.headers["content-length"]==t?"completo":"INCOMPLETO"));
        setTimeout(()=>{if(m===me){me.t=Date.now();me.state=o.autoplay?"PLAYING":"PAUSED";ms()}},START)}).on("error",e=>say("AUDIO MAL",e.message))}
    else if(o.type=="PLAY"){go("PLAYING");say("SIGUE",pos().toFixed(1));ms(o.requestId)}
    else if(o.type=="PAUSE"){go("PAUSED");say("PAUSA",pos().toFixed(1));ms(o.requestId)}
    else if(o.type=="SEEK"){m.at=o.currentTime;m.t=Date.now();say("SALTA",o.currentTime.toFixed(1));ms(o.requestId)}
    else if(o.type=="GET_STATUS")ms(o.requestId)
  }});
  mandos.pausa=()=>{go("PAUSED");ms()};mandos.sigue=()=>{go("PLAYING");ms()};mandos.otra=()=>{running=false;rs(0)};
}).listen(8009,"0.0.0.0",()=>say("LISTO"));
const mandos={};
http.createServer((q,r)=>{const k=q.url.slice(1);if(k==="log")return r.end(log.join("\n"));say("MANDO",k);mandos[k]&&mandos[k]();r.end()}).listen(8010,"127.0.0.1");
