'use strict';
Object.assign(paths, {
  camera:'M3 7h4l2-3h6l2 3h4v13H3z M16 13a4 4 0 1 1-8 0 4 4 0 1 1 8 0',
  phone:'M7 2h10q2 0 2 2v16q0 2-2 2H7q-2 0-2-2V4q0-2 2-2 M11 19h2',
  server:'M3 4h18v6H3z M3 14h18v6H3z M7 7h.5M7 17h.5',
  logout:'M10 4H4v16h6 M9 12h12m-5-5 5 5-5 5',
  segments:'M3 6h3v3H3zM10 7.5h11M3 15h3v3H3zM10 16.5h11',
  minus:'M5 12h14', dots:'M4 12h.1M12 12h.1M20 12h.1',
  save:'M3 6h13M3 11h10M3 16h6m8-4v9m-4.5-4.5h9'
});
const $=s=>document.querySelector(s);
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const norm=s=>s.toLowerCase().normalize('NFD').replace(/\p{M}/gu,'').replace(/đ/g,'d').trim();
const match=(s,q)=>norm(s).includes(norm(q));
function highlight(s,q){
  const start=norm(s).indexOf(norm(q)),end=start+norm(q).length;
  return start<0||!norm(q)?esc(s):esc(s.slice(0,start))+'<strong class="match">'+esc(s.slice(start,end))+'</strong>'+esc(s.slice(end));
}
const names=['Khoai Lang Thang','Sơn Tùng M-TP','Nhạc Của Mình','Bếp Nhà Mây','Giang Ơi','Hương Đồng','Đen Vâu','An Nhiên','Bước Chân Việt','Chạm Công Nghệ','Đi Để Kể','Đức Phúc','Em Vào Bếp','Hà Anh Tuấn','Khoa Học Vui','Linh Đi Đâu','Mê Máy Ảnh','Nắng Studio','Phê Phim','Quang Vinh','Sống Xanh','Thái Công','Vũ.','Yêu Tiếng Việt','Chuyện Đà Lạt','Vietcetera','Radio Buổi Tối','Bản Đồ Việt Nam','Minh Tâm','Bếp Nhà Hà','Đường Lên Đỉnh Núi','Học Cùng Trang','Cà Phê Sáng','Trúc Nhân','Nhà Của Gió','Tuấn Du Lịch','The Daily Show','Kurzgesagt','Great Big Story','TED-Ed'];
const shortNames=['Khoai','Sơn Tùng','Nhạc Việt','Bếp Mây','Giang Ơi','Hương','Đen','An Nhiên','Bước Chân','Công nghệ','Đi Để Kể','Đức Phúc','Vào Bếp','Anh Tuấn','Khoa học','Linh','Máy ảnh','Nắng','Phê Phim','Vinh','Sống Xanh','Thái Công','Vũ.','Tiếng Việt','Đà Lạt','Vietcetera','Radio','Bản đồ','Minh Tâm','Bếp Hà','Leo núi','Trang','Cà phê','Trúc Nhân','Nhà Gió','Tuấn','Daily Show','Kurzgesagt','Big Story','TED-Ed'];
const channels=names.map((name,id)=>({id,name,sub:true,bell:id%3!==1,order:40-id}));
channels[9].sub=false;
const titles=['Hà Giang mùa lúa chín – Đi giữa những tầng mây','Những bản nhạc Việt cho một chiều thật chậm','Một ngày lênh đênh trên vịnh Hạ Long','Góc làm việc gọn gàng cho người thích tối giản','Hội An khi phố vừa lên đèn','Đà Lạt, những ngày chẳng vội','Bí quyết nấu tô mì Quảng đậm vị quê nhà','Đảo nhỏ giữa biển xanh Phú Yên','Từ Hà Giang đến cao nguyên đá Đồng Văn','Sơn Tùng M-TP – Chuyện sau sân khấu','Bình minh trên biển Nha Trang','Chọn máy tính cho người mới học thiết kế','Dạo một vòng phố cổ Hà Nội','Đà Lạt trong một chiều mưa','Bữa cơm nhà với ba món đơn giản','Làng chài bên bờ vịnh','Mùa vàng Tây Bắc qua ống kính của tôi','Đêm nhạc mộc cùng Hà Anh Tuấn','Gió trên đảo Lý Sơn','Học dựng video trong 20 phút','Phố quen và những quán cà phê','Cuối tuần trên đồi thông','Bún bò Huế trong căn bếp nhỏ','Chèo thuyền ngắm hoàng hôn','Việt Nam qua những cung đường ven núi','Chuyện của Đen và những chuyến đi','Mùa hè bên bờ biển','Năm mẹo chụp ảnh bằng điện thoại','Hội An trong ký ức','Lên đồi săn mây sáng sớm','Món ngon miền Trung','Vịnh biển nhìn từ trên cao'];
const authors=[0,2,8,9,4,24,3,15,35,1,10,9,32,34,12,0,30,13,27,31,4,24,29,19,8,6,5,16,10,17,3,15];
const videos=titles.map((title,id)=>({id,title,c:authors[id],length:[1134,2525,854,1222,49,730,954,543][id%8],type:[4,12,20,28].includes(id)?'Shorts':[7,17].includes(id)?'Trực tiếp':'Video',music:[1,9,17,25].includes(id),views:[128,82,56,45,312,98,23,79][id%8]+' nghìn lượt xem',age:id<3?[18,32,51][id]+' phút trước':id<13?(id-2)+' giờ trước':Math.floor(id/6)+' ngày trước'}));
videos[24].length=2525;
const days=['Hôm nay','Hôm qua','Tuần này','Trước đó'];
let historyItems=[5,9,6,11,16,3,12,18,20,21,22,24,26,27,30].map((id,i)=>({id,day:Math.min(3,Math.floor(i/3)),progress:[.45,.68,1,.28,1][i%5]}));
let groups=[{id:1,name:'Du lịch',ids:[0,5,8,10,15,19,24,27,30,35]},{id:2,name:'Âm nhạc',ids:[1,2,6,11,13,22,26,33]},{id:3,name:'Ẩm thực',ids:[3,12,29,32]},{id:4,name:'Học tập',ids:[9,14,16,23,31,37,39]}];
let lists=[{id:1,name:'Đi khắp Việt Nam',ids:[2,0,4,7,8,13],own:true},{id:2,name:'Nhạc cho ngày mới',ids:[1,9,17,25],own:true},{id:3,name:'Vào bếp cuối tuần',ids:[6,14,22],own:true},{id:4,name:'Góc học tập',ids:[3,11,19,27],own:true},{id:5,name:'Theo dấu chân Khoai',ids:[0,15],c:0,saved:true},{id:6,name:'Những miền biển xanh',ids:[2,7,10,18],c:8,saved:true}];
lists.unshift({id:7,name:'Việt Nam qua từng cung đường',ids:[0,8,16,5,29,2,18,23,15,31,26,24,10,13,21,27],c:8,saved:true,resume:{id:24,seconds:1394}});
historyItems.unshift({id:24,day:0,progress:1394/videos[24].length});
let recent=[7,5,2,1], later=[3,4,13,16,22],queries=['Hà Giang','Sơn Tùng M-TP','Món ngon miền Trung'];
let downloads=[{id:11,p:45,q:'720p',paused:false},{id:2,p:100,q:'1080p'},{id:9,p:100,q:'720p'}];
let queue=[],hidden=[],nextId=100;
const settings=['Chung','Giao diện','Trình phát','SponsorBlock','Thông báo','Tài khoản và đồng bộ','Nhập/Xuất dữ liệu','Giới thiệu'];
const setIcons=['settings','moon','play','shield','bell','user','sort','info'];
const prefs={trend:false,dark:false,autoplay:true,sponsor:true,alerts:true,repeat:false};
let account='GenTube',username='Tiên',server='gentube-sync.tientv.xyz',region='Việt Nam';
const regions=['Việt Nam','Hoa Kỳ','Nhật Bản','Hàn Quốc'];
const options={quality:['Chất lượng','Tự động','1080p','720p','480p','360p'],speed:['Tốc độ','0,5×','1×','1,25×','1,5×','2×'],cc:['Phụ đề','Tắt','Tiếng Việt','Tiếng Anh'],track:['Luồng âm thanh','Gốc','Tiếng Việt','Tiếng Anh'],sleep:['Hẹn giờ tắt','Tắt','15 phút','30 phút','60 phút']};
let playback={quality:1,speed:2,cc:1,track:1,sleep:1};
let playingList=null,resumeAt=0;
let current=null,playing=false,position=0,full=false,sleepAt=0,pip=false;
let route=fresh('subs'),stack=[],sheet=null;
let listOrder=0,undo=null,toastTimer;
const roots={home:['Trang chủ','home'],subs:['Đăng ký','subs'],trend:['Thịnh hành','trending'],library:['Thư viện','library']};
const hashPages=['subs','home','library','history','channels','welcome','offline','empty','loading','error','settings','downloads','search','player','audio','blank','channel','groups'];
const chanSort=['A–Z','Mới đăng ký','Có video mới'],feedFilters=['Ẩn video đã xem','Ẩn Shorts','Ẩn video trực tiếp'];
const progress=id=>historyItems.find(h=>h.id===id)?.progress||0;
const unread=id=>videos.filter(v=>v.c===id&&!progress(v.id)).length;
const active=()=>channels.filter(c=>c.sub);
const group=id=>groups.find(g=>g.id===id),list=id=>lists.find(l=>l.id===id);
const time=t=>Math.floor(t/60)+':'+String(Math.floor(t%60)).padStart(2,'0');
const btn=(action,label,ic='',cls='row',end='')=>`<button class="${cls}" data-act="${action}"${cls==='current'?' aria-current="page"':cls.startsWith('chip')?` aria-pressed="${cls.includes('selected')}"`:''}>${ic?icon(ic):''}<span>${label}</span>${end}</button>`;
const ib=(act,ic,label)=>`<button class="ib" data-act="${act}" aria-label="${esc(label)}" title="${esc(label)}">${icon(ic)}</button>`;
const primary=(act,label,ic='')=>btn(act,label,ic,'primary');
const link=(act,label,ic='')=>btn(act,label,ic,'link');
const chip=(act,label,on=false,ic='')=>btn(act,label,ic,'chip'+(on?' selected':''));
const row=(act,label,ic='',hint='')=>btn(act,label,ic,'row',`<small>${esc(hint)}</small>${icon('next',18)}`);
const toggle=(key,label)=>btn('toggle:'+key,label,'','row',`<i class="switch ${prefs[key]?'on':''}" aria-label="${prefs[key]?'Bật':'Tắt'}"></i>`);
const title=(s,action='')=>`<div class="section"><h2>${s}</h2>${action}</div>`;
const note=s=>`<p class="note">${s}</p>`;
const empty=(s,ic='list',extra='')=>`<div class="empty">${icon(ic,36)}<h3>${s}</h3>${extra}</div>`;
const wrap=s=>`<div class="pad">${s}</div>`;
const tabs=(items,index,act='tab')=>`<div class="tabs">${items.map((t,i)=>btn(act+':'+i,t,'',i===index?'active':'')).join('')}</div>`;
const chips=(items,index,act='filter')=>`<div class="chips">${items.map((t,i)=>chip(act+':'+i,t,i===index)).join('')}</div>`;
const optionsRows=(items,index,act)=>items.map((t,i)=>btn(act+':'+i,esc(t),'','row'+(index===i?' accent':''),index===i?icon('check'):'')).join('');
const searchBar=placeholder=>`<div class="search">${icon('search',21)}<input id="query" autocomplete="off" type="search" spellcheck="false" enterkeyhint="search" placeholder="${placeholder}" aria-label="${placeholder}" value="${esc(route.q)}">${ib('clear','close','Xoá từ khoá')}</div>`;
const field=(id,label,value='',type='text')=>`<label class="field">${label}<input id="${id}" type="${type}" maxlength="80" autocomplete="off" value="${esc(value)}"></label>`;
function thumb(id,showProgress=true){
  const v=videos[id],p=progress(id);
  return `<div class="thumb">${artwork(id)}<b class="duration">${v.type==='Trực tiếp'?'Trực tiếp':time(v.length)}</b>${p&&showProgress?`<i class="track"><i style="width:${p*100}%"></i></i>`:''}</div>`;
}
function video(id,mode='small',act='play'){
  const v=videos[id],c=channels[v.c],hero=mode==='hero',rail=mode==='rail';
  return `<article class="video ${mode}" data-hold="videoMenu:${id}"><button class="open" data-act="${act}:${id}">${thumb(id)}<div class="caption">${hero?avatar(v.c):''}<div><b>${highlight(v.title,route.q)}</b><small>${c.name}${hero?' · '+(v.type==='Shorts'?'Shorts · ':'')+v.views+' · '+v.age:rail?'':`<br>${v.type==='Shorts'?'Shorts · ':''}${v.age}`}</small></div></div></button>${rail?'':mode==='history'?ib('removeHistory:'+id,'close','Xoá khỏi lịch sử'):ib('videoMenu:'+id,'more','Tuỳ chọn video')}</article>`;
}
const rows=(ids,mode='small')=>ids.map(id=>video(id,mode)).join('');
const rail=ids=>`<div class="rail">${rows(ids,'rail')}</div>`;
function playlistRow(l,history=false){
  return `<div class="pair"><button class="playlist" data-act="list:${l.id}"><div class="cover">${l.ids.length?artwork(l.ids[0]):icon('list',30)}<i>${icon('list',16)} ${l.ids.length}</i></div><div><b>${highlight(l.name,route.q)}</b><small>${l.own?l.ids.length+' video':channels[l.c].name}</small></div></button>${history?ib('removeRecent:'+l.id,'close','Xoá khỏi lịch sử'):ib('listMenu:'+l.id,'more','Tuỳ chọn playlist')}</div>`;
}
function channelRow(c){
  const n=unread(c.id);
  return `<div class="pair channelRow" data-hold="channelMenu:${c.id}"><button class="channelName" data-act="channel:${c.id}">${avatar(c.id)}<span>${highlight(c.name,route.q)}<small>${n?n+' video mới':'Không có video mới'}</small></span>${n?'<i class="dot"></i>':''}</button>${c.sub?ib('bell:'+c.id,c.bell?'bell':'mute',c.bell?'Tắt thông báo':'Bật thông báo'):primary('subscribe:'+c.id,'Đăng ký')}</div>`;
}
function groupBar(isChannels){
  const g=group(route.group),n=route.filters.length+(route.old?1:0);
  return `<div class="bar"><button class="groupChoice" data-act="groupsFilter"><span>${g?esc(g.name):'Tất cả nhóm'}</span>${icon('down',17)}</button>${isChannels?link('sortChannels',chanSort[route.sort],'sort'):link('feedOptions','Lọc và sắp xếp'+(n?' ('+n+')':''),'filter')}</div>`;
}
function subscriptions(){
  const all=active(),inGroup=c=>!route.group||group(route.group)?.ids.includes(c.id);
  if(!all.length)return empty('Bạn chưa đăng ký kênh nào','subs',note('Đăng ký kênh để xem video mới tại đây.')+primary('search','Tìm kênh','search')+link('settings:6','Nhập danh sách đăng ký'));
  if(route.tab===1){
    const filtered=all.filter(c=>inGroup(c)&&match(c.name,route.q));
    const byName=(a,b)=>a.name.localeCompare(b.name,'vi');
    filtered.sort([byName,(a,b)=>b.order-a.order,(a,b)=>unread(b.id)-unread(a.id)||byName(a,b)][route.sort]);
    let initial='';
    const html=filtered.map(c=>{
      const letter=c.name[0].toUpperCase();
      const sep=route.sort===0&&letter!==initial?`<h3 class="letter">${letter}</h3>`:'';
      initial=letter;return sep+channelRow(c);
    }).join('');
    return wrap(groupBar(true)+`<div class="bar summary"><small>${filtered.length} kênh</small>${link('groups','Quản lý nhóm','group')}</div>`+(html||empty('Không tìm thấy kênh','search',link('resetFilters','Xem tất cả kênh'))));
  }
  const sorted=all.filter(inGroup).sort((a,b)=>(unread(b.id)>0)-(unread(a.id)>0));
  const ids=videos.filter(v=>channels[v.c].sub&&inGroup(channels[v.c])&&!hidden.includes(v.id)&&!route.filters.some(f=>[progress(v.id)===1,v.type==='Shorts',v.type==='Trực tiếp'][f])).map(v=>v.id);
  if(route.old)ids.reverse();
  const strip=`<div class="rail faces">${sorted.map(c=>`<button aria-label="${c.name}" title="${c.name}" data-act="channel:${c.id}" data-hold="channelMenu:${c.id}"><div>${avatar(c.id)}${unread(c.id)?'<i class="dot"></i>':''}</div><span>${shortNames[c.id]}</span></button>`).join('')}</div>`;
  return wrap(strip+groupBar(false)+(ids.length?rows(ids,'hero'):empty('Không có video phù hợp','subs',link('resetFilters','Bỏ bộ lọc'))));
}
function library(blank=false){
  const watched=blank?[]:historyItems.filter(h=>h.progress<1).map(h=>h.id);
  const own=blank?[]:lists.filter(l=>l.own).sort(listOrder?(a,b)=>a.name.localeCompare(b.name,'vi'):(a,b)=>b.id-a.id);
  const saved=blank?[]:lists.filter(l=>l.saved);
  return wrap(`<div class="shortcuts">${[['history','Lịch sử xem','history',historyItems.length],['later','Xem sau','bookmark',later.length],['downloads','Tải về','download',downloads.filter(d=>d.p===100).length]].map(([a,t,i,n])=>btn(a,t,i,'shortcut',`<small>${blank?0:n} video</small>`)).join('')}</div>`+
  title('Xem tiếp',watched.length?link('continue','Tất cả','next'):'')+(watched.length?rail(watched):note('Chưa có video đang xem dở.'))+
  title('Playlist của tôi',link('newList','Tạo playlist','plus'))+(own.length?`<div class="listSort">${link('listSort',listOrder?'A–Z':'Mới nhất','sort')}</div>`+own.map(l=>playlistRow(l)).join(''):note('Bạn chưa tạo playlist nào.'))+
  title('Playlist đã lưu')+(saved.map(l=>playlistRow(l)).join('')||note('Chưa lưu playlist từ kênh khác.')));
}
function historyPage(){
  let content=account?`<div class="sync">${icon('check',17)} Đồng bộ với tài khoản ${account}</div>`:'';
  if(route.tab===1){
    const found=recent.map(list).filter(l=>l&&match(l.name,route.q));
    return wrap(content+title('Đã mở gần đây')+(found.map(l=>playlistRow(l,true)).join('')||empty(route.q?'Không tìm thấy playlist':'Chưa mở playlist nào','history')));
  }
  const found=historyResults();
  return wrap(chips(['Tất cả','Đang xem dở','Đã xem xong'],route.filter)+content+
    (found.length?days.map((d,i)=>{
      const subset=found.filter(h=>h.day===i);
      return subset.length?title(d,subset[0]===found[0]?link('playHistory','Phát tất cả','play'):'')+rows(subset.map(h=>h.id),'history'):'';
    }).join(''):empty(historyItems.length?'Không tìm thấy video':'Chưa có lịch sử xem','history',historyItems.length?link('resetFilters','Bỏ bộ lọc'):link('home','Về Trang chủ'))));
}
function historyResults(){
  return historyItems.filter(h=>match(videos[h.id].title+' '+channels[videos[h.id].c].name,route.q)&&[true,h.progress<1,h.progress===1][route.filter]);
}
function trendIds(){return [4,9,16,6,18,3,25,13].map(i=>(i+regions.indexOf(region)*3)%videos.length).filter(i=>!hidden.includes(i));}
function home(){
  const watching=historyItems.filter(h=>h.progress<1).map(h=>h.id);
  const latest=videos.filter(v=>channels[v.c].sub&&!hidden.includes(v.id)).slice(0,4).map(v=>v.id);
  return wrap(title('Xem tiếp',link('history','Lịch sử xem','history'))+(watching.length?rail(watching):note('Chưa có video đang xem dở.'))+
    title('Từ kênh đã đăng ký',link('subs','Tất cả','next'))+(rows(latest)||link('search','Tìm kênh'))+
    title('Thịnh hành',link('region',region,'down'))+rail(trendIds())+
    title('Playlist đã lưu')+(lists.filter(l=>l.saved).map(l=>playlistRow(l)).join('')||note('Chưa lưu playlist nào.')));
}
function results(){
  const q=route.q.trim(),f=route.filter;
  if(!q)return wrap(title('Tìm kiếm gần đây')+(queries.map((t,i)=>`<div class="pair">${btn('query:'+i,esc(t),'history')}${ib('removeQuery:'+i,'close','Xoá tìm kiếm')}</div>`).join('')||note('Chưa có tìm kiếm nào.'))+title('Kênh gợi ý')+channels.slice(0,6).map(c=>channelRow(c)).join(''));
  const v=videos.filter(v=>match(v.title+' '+names[v.c],q)&&(f!==4||v.music)),c=channels.filter(c=>match(c.name,q)),l=lists.filter(l=>match(l.name,q));
  const hints=[...c.map(c=>c.name),...v.map(v=>v.title),...l.map(l=>l.name)].slice(0,3);
  const part=(t,items)=>items.length?title(t)+items.join(''):'';
  const html=([0,2].includes(f)?part('Kênh',c.map(c=>channelRow(c))):'')+([0,1,4].includes(f)?part(f===4?'Nhạc':'Video',v.map(v=>video(v.id))):'')+([0,3].includes(f)?part('Playlist',l.map(l=>playlistRow(l))):'');
  return wrap((route.sent?'':hints.map(s=>btn('suggest',highlight(s,q),'search','suggest')).join(''))+chips(['Tất cả','Video','Kênh','Playlist','Nhạc'],f)+(html||empty('Không có kết quả','search',note('Thử từ khoá hoặc bộ lọc khác.'))));
}
function channelPage(){
  const c=channels[route.id],t=route.tab;
  const subset=videos.filter(v=>v.c===c.id&&v.type===['Video','Shorts','Trực tiếp'][t]);
  return `<div class="banner">${artwork([2,5,4,7][c.id%4])}</div>`+wrap(`<div class="profile">${avatar(c.id)}<div><h2>${c.name}</h2><small>${(c.id+2)*75} nghìn người đăng ký</small></div></div><div class="subscribe">${btn('subscribe:'+c.id,c.sub?'Đã đăng ký':'Đăng ký','',c.sub?'muted':'primary')}${c.sub?ib('bell:'+c.id,c.bell?'bell':'mute','Thông báo'):''}${ib('shareChannel:'+c.id,'share','Chia sẻ kênh')}</div>`)+
  tabs(['Video','Shorts','Trực tiếp','Playlist','Giới thiệu'],t)+wrap(t===4?note('Chào bạn đến với '+c.name+'! Cùng khám phá những câu chuyện mới mỗi tuần.'):t===3?lists.filter(l=>l.c===c.id).map(l=>playlistRow(l)).join('')||empty('Chưa có playlist'):rows(subset.map(v=>v.id))||empty('Chưa có video trong mục này','play'));
}
function resumeFor(l){
  const r=l.resume;
  if(!r||!l.ids.includes(r.id))return null;
  const index=l.ids.indexOf(r.id);
  if(r.seconds<videos[r.id].length)return {...r,index};
  return index+1<l.ids.length?{id:l.ids[index+1],index:index+1,seconds:0}:null;
}
function playlistPage(){
  const l=list(route.id),resume=resumeFor(l);
  const cover=`<div class="bigCover">${l.ids.length?artwork(l.ids[0]):icon('list',50)}</div><h2>${esc(l.name)}</h2>`+note((l.own?'Của tôi':names[l.c])+' · '+l.ids.length+' video');
  if(!l.ids.length)return wrap(cover+empty('Playlist chưa có video','list',link('search','Tìm video để thêm','search')));
  const mark=l.saved?'Bỏ đánh dấu':'Đánh dấu';
  const buttons=`<div class="playActions ${resume?'resumable':''}">
    ${resume?primary('resume','Xem tiếp · Tập '+(resume.index+1),'play')+btn('playList','Phát từ đầu','','muted'):primary('playList','Phát tất cả','play')}
    <button class="ib muted" data-act="saveList:${l.id}" title="${mark}" aria-label="${mark}" aria-pressed="${!!l.saved}">${icon(l.saved?'check':'bookmark',20)}</button>
  </div>`;
  const episode=(id,i)=>{
    const active=resume?.id===id&&resume.seconds>0;
    return `<article class="video episode" data-hold="videoMenu:${id}">
      <button class="open" data-act="episode:${id}">
        <div class="thumb">${artwork(id)}<b class="duration">${time(videos[id].length)}</b>
          ${active?`<i class="track"><i style="width:${100*resume.seconds/videos[id].length}%"></i></i>`:''}</div>
        <div class="caption"><div><small>Tập ${i+1}${active?` <strong>Đang xem</strong> · <time>${time(resume.seconds)}</time>`:''}</small><b>${videos[id].title}</b></div></div>
      </button>${ib('videoMenu:'+id,'more','Tuỳ chọn video')}</article>`;
  };
  const pinned=resume?.seconds&&resume.index>1?episode(resume.id,resume.index)+`<h3 class="episodesTitle">Tất cả các tập</h3>`:'';
  return wrap(cover+buttons+pinned+l.ids.map(episode).join(''));
}
function downloadPage(){
  const ongoing=downloads.filter(d=>d.p<100),done=downloads.filter(d=>d.p===100);
  return wrap((ongoing.length?title('Đang tải')+ongoing.map(d=>video(d.id)+`<div class="download"><progress max="100" value="${d.p}" id="progress${d.id}"></progress><small id="percent${d.id}">${d.p}% · ${d.q}</small>${link('pauseDownload:'+d.id,d.paused?'Tiếp tục':'Tạm dừng')}${link('cancelDownload:'+d.id,'Huỷ')}</div>`).join(''):'')+title('Đã tải về')+(done.map(d=>video(d.id)+`<div class="bar"><small>${d.q}</small>${link('cancelDownload:'+d.id,'Xoá bản tải về','trash')}</div>`).join('')||empty('Chưa có video đã tải','download',link('home','Tìm video'))));
}
const places=[
  ['phone','Chỉ trên máy này','Lưu trên máy, không cần tài khoản.'],
  ['user','Tài khoản GenTube','Giữ kênh đăng ký, playlist và lịch sử xem trên mọi máy.'],
  ['server','Piped','Dùng lại playlist từ tài khoản có sẵn.']
];
function storageMode(){return account==='GenTube'?1:account?2:0;}
function choices(mode){
  return `<div role="radiogroup" aria-label="Nơi lưu dữ liệu">${places.map(([ic,name,desc],i)=>
    (i===2?'<h3 class="advancedTitle">Nâng cao</h3>':'')+
    `<button data-act="mode:${i}" class="choice ${i===2?'advanced':''}" role="radio" aria-checked="${mode===i}">
    ${icon(ic)}<span>${name}<small>${desc}</small></span><i class="radio"></i></button>`).join('')}</div>`;
}
function welcome(){
  return wrap(`<div class="intro"><img src="gentube-mark-v3.svg" width="80" height="72" alt="GenTube"><h1>Chào mừng đến với GenTube</h1>${note('Bạn muốn lưu dữ liệu ở đâu?')}</div>`+
    choices(route.mode??0)+`<div class="welcomeActions">${primary('proceed','Tiếp tục')}${link('restore','Khôi phục bản sao lưu','history')}</div>`);
}
function accountPage(){
  const mode=storageMode();
  return `<h3 class="placeTitle">Nơi lưu dữ liệu</h3>`+choices(mode)+(mode?
    `<div class="identity">${icon('user')}<div><b>${esc(username)} · ${account}</b><small>Đã đăng nhập</small></div></div>
    <button class="row syncStatus" data-act="sync">${icon('history')}<span><b id="syncLabel" aria-live="polite">${syncLabel()}</b><small id="syncAction">${sync.expired?'Đăng nhập lại':'Đồng bộ ngay'}</small></span>${icon('next',18)}</button>`+
    row('server','Địa chỉ máy chủ','server',server)+row('logout','Đăng xuất','logout')+btn('deleteAccount','Xoá tài khoản','trash','row danger'):
    title('Chưa đăng nhập')+note('Dữ liệu chỉ lưu trên máy này.'));
}
function chooseStorage(mode){
  if(mode===storageMode()){
    if(route.page==='welcome')navigate('home');
    return;
  }
  if(sync.pending||!mode){openSheet('logout');return;}
  openSheet('login',mode);
}
function settingsPage(){
  if(route.id==null)return wrap(settings.map((t,i)=>row('settings:'+i,t,setIcons[i])).join('')+title('Bản thử')+row('demos','Các màn xem thử','grid'));
  const data=[
    ()=>toggle('trend','Hiện tab Thịnh hành')+row('region','Khu vực thịnh hành','trending',region),
    ()=>toggle('dark','Giao diện tối')+note('Áp dụng cho tất cả màn hình.'),
    ()=>toggle('autoplay','Tự động phát video tiếp theo')+row('option:quality','Chất lượng mặc định','play',options.quality[playback.quality])+row('option:speed','Tốc độ phát','clock',options.speed[playback.speed]),
    ()=>toggle('sponsor','Bỏ qua đoạn tài trợ')+note('Khi GenTube bỏ qua một đoạn, bạn có thể chọn Hoàn tác để xem lại.'),
    ()=>toggle('alerts','Thông báo video mới')+row('channels','Chọn kênh nhận thông báo','bell'),
    accountPage,
    ()=>row('import','Nhập danh sách đăng ký','subs')+row('restore','Khôi phục bản sao lưu','history')+row('export','Xuất bản sao lưu','download')+note('Các thao tác với tệp được mô phỏng trong bản thử.'),
    ()=>`<div class="intro"><img src="gentube-mark-v3.svg" alt="" width="71" height="64"><h2>GenTube</h2>${note('Bản demo')}${note('Xem video YouTube không quảng cáo, không cần tài khoản Google.')}${note('Giấy phép GPLv3')}</div>`
  ];
  return wrap(data[route.id]());
}
function chapters(){
  if([3,13,19,26].includes(current)||videos[current].type!=='Video')return [];
  return ['Mở đầu','Câu chuyện chính','Khoảnh khắc đáng nhớ','Lời kết'].map((name,i)=>({name,start:Math.floor(videos[current].length*[0,.17,.54,.86][i])}));
}
function currentList(){
  const l=list(playingList);
  return l?.ids.includes(current)?l:null;
}
function playerLinks(){
  const l=currentList();
  const label=l?`Danh sách · Tập ${l.ids.indexOf(current)+1}/${l.ids.length}`:queue.length?'Tiếp theo · '+queue.length:'';
  const links=(chapters().length?link('chapters','Mục lục','segments'):'')+(label?link('queue',label,'list'):'');
  return links?`<div class="playerLinks">${links}</div>`:'<div class="noLinks"></div>';
}
function playerActions(v){
  const saved=later.includes(current)||lists.some(l=>l.own&&l.ids.includes(current));
  const items=[
    ['shareVideo:'+current,'share','Chia sẻ','Chia sẻ video'],
    ['download:'+current,'download','Tải về','Tải video về máy'],
    ['save:'+current,'bookmark','Lưu','Lưu vào playlist'],
    ['audio','audio','Chỉ nghe','Chỉ phát âm thanh'],
    ['camera','camera','Chụp ảnh','Chụp màn hình video']
  ];
  const rating=(key,label)=>`<button class="ib ${v.vote===key?'accent':''}" data-act="${key}" aria-label="${label}" aria-pressed="${v.vote===key}">${icon(key,20)}</button>`;
  return `<div class="ratings"><small>${v.views} · ${v.age}</small>${rating('like','Thích')}${rating('dislike','Không thích')}</div>
    <div class="playerActions">${items.map(([act,ic,label,desc])=>
      `<button data-act="${act}" data-hold="tip:${desc}" title="${desc}" class="${ic==='bookmark'&&saved?'saved':''}">${icon(ic)}${label}</button>`).join('')}</div>`;
}
function chapterRows(){
  const marks=chapters(),index=marks.findLastIndex(m=>m.start<=position);
  return marks.map((m,i)=>`<button class="row mark ${index===i?'accent':''}" data-act="chapter:${i}"><time>${time(m.start)}</time><span>${m.name}</span>${index===i?icon('play',17):''}</button>`).join('');
}
function episodeRows(l){
  return `<div class="episodeList">${l.ids.map((id,i)=>`<button class="row ${current===id?'accent':''}" data-act="jump:${id}">
    <span><small>Tập ${i+1}${current===id?' · Đang phát':''}</small>${videos[id].title}</span>${current===id?icon('play',18):''}</button>`).join('')}</div>`;
}
function player(audio=false){
  const v=videos[current],c=channels[v.c],pc=position/v.length*100;
  const controls=`<div class="controls">${ib('rewind','history','Lùi 10 giây')}${ib('togglePlay',playing?'pause':'play',playing?'Tạm dừng':'Phát')}${ib('nextVideo','skip','Video tiếp theo')}</div>`;
  const slider=`<div class="timeline"><span id="elapsed">${time(position)}</span><div class="seek">${chapters().slice(1).map(ch=>`<i style="left:${ch.start/v.length*100}%"></i>`).join('')}<input id="seek" type="range" min="0" max="${v.length}" step="1" value="${position}" style="--pc:${pc}%" aria-label="Tiến trình phát"></div><span>${time(v.length)}</span>${audio?'':ib('full','full',full?'Thu nhỏ màn hình':'Toàn màn hình')}</div>`;
  const tools=`<div class="bar">${ib('minimize','down','Thu nhỏ')}${ib('playOptions','settings','Tuỳ chọn phát')}</div>`;
  const l=currentList();
  const heading=`<h2>${l?'Tập '+(l.ids.indexOf(current)+1)+' · ':''}${v.title}</h2>${resumeAt?`<small class="resumeAt">Tiếp tục từ ${time(resumeAt)}</small>`:''}`;
  if(audio)return wrap(tools+`<div class="audioArt">${artwork(current)}</div><div class="center">${heading}${note(c.name)}</div>${slider}${controls}`+playerLinks()+primary('videoMode','Xem video','play'));
  const stage=`<div class="player">${artwork(current)}<div class="scrim" id="picture">${tools}${controls}${slider}</div></div>`;
  if(full)return stage;
  return stage+wrap(playerLinks()+heading+playerActions(v)+
    `<div class="pair creator"><button class="channelName" data-act="channel:${c.id}">${avatar(c.id)}<b>${c.name}</b></button>${btn('subscribe:'+c.id,c.sub?'Đã đăng ký':'Đăng ký','',c.sub?'muted':'primary')}</div>`+
    row('description','Mô tả','info')+row('comments','Bình luận','group','3')+title('Video liên quan')+rows(videos.filter(x=>x.id!==current&&!hidden.includes(x.id)).slice(0,5).map(x=>x.id)));
}
function makeHeader(){
  const {page:p,id,tab}=route;
  const root=roots[p],namesMap={history:'Lịch sử xem',search:'Tìm kiếm',later:'Xem sau',downloads:'Tải về',settings:settings[id]||'Cài đặt',groups:'Quản lý nhóm',channel:'Kênh',list:'Playlist',welcome:'',offline:'Không có mạng',empty:'Đăng ký',blank:'Thư viện',loading:'Đăng ký',error:'Trình phát'};
  if(['player','audio'].includes(p))return '';
  const brand=`<img src="gentube-mark-v3.svg" alt="" width="26" height="23">`;
  const left=root?brand:ib('back','back','Quay lại');
  const right=root?ib('search','search','Tìm kiếm')+ib('settings','settings','Cài đặt'):p==='history'?ib('historyMenu','more','Tuỳ chọn lịch sử'):p==='list'?ib('listMenu:'+id,'more','Tuỳ chọn playlist'):p==='channel'?ib('search','search','Tìm kiếm'):'';
  return `<div class="top ${root?'root':''}">${left}<h1>${root?(p==='home'?'GenTube':root[0]):namesMap[p]||''}</h1>${right}</div>`+
    (p==='subs'?tabs(['Video mới',`Kênh <em>${active().length}</em>`],tab)+(tab?searchBar('Tìm trong kênh đã đăng ký'):''):p==='history'?tabs(['Video','Playlist'],tab)+searchBar(tab?'Tìm playlist đã mở':'Tìm trong lịch sử'):p==='search'?searchBar('Tìm video, kênh, playlist'):'');
}
function pageBody(){
  const pages={subs:subscriptions,home,library,history:historyPage,search:results,channel:channelPage,downloads:downloadPage,list:playlistPage,settings:settingsPage,welcome,player,audio:()=>player(true),
    groups:()=>wrap(title('Nhóm kênh',link('newGroup','Tạo nhóm','plus'))+(groups.map(g=>row('groupMenu:'+g.id,esc(g.name),'group',g.ids.filter(i=>channels[i].sub).length+' kênh')).join('')||note('Chưa có nhóm nào.'))),
    trend:()=>wrap(title('Khu vực',link('region',region,'down'))+rows(trendIds(),'hero')),
    later:()=>wrap(rows(later)||empty('Chưa có video xem sau','bookmark',link('home','Tìm video'))),
    offline:()=>empty('Bạn đang ngoại tuyến','offline',note('Kiểm tra kết nối mạng hoặc xem video đã tải về.')+primary('downloads','Xem video đã tải','download')+link('subs','Thử lại')),
    empty:()=>empty('Bạn chưa đăng ký kênh nào','subs',primary('search','Tìm kênh','search')+link('settings:6','Nhập danh sách đăng ký')),
    blank:()=>library(true),
    loading:()=>wrap(`<div class="skeleton" aria-label="Đang tải">${repeat(3,()=>'<div></div><i></i><i></i>')}</div>`+link('subs','Xem khi tải xong')),
    error:()=>empty('Không phát được video','play',note('Có lỗi khi tải video. Vui lòng thử lại.')+primary('play:0','Thử lại','history'))};
  return pages[route.page]();
}
const demos={subs:'Đăng ký',channels:'Kênh đã đăng ký',library:'Thư viện',history:'Lịch sử xem',welcome:'Chào mừng',home:'Trang chủ',search:'Tìm kiếm',player:'Trình phát',audio:'Chỉ âm thanh',channel:'Kênh',downloads:'Tải về',settings:'Cài đặt',offline:'Không có mạng',empty:'Chưa đăng ký kênh',blank:'Thư viện trống',loading:'Đang tải',error:'Lỗi phát video'};
function sheetPage(){
  const {type:t,id}=sheet,c=channels[id],g=group(id),l=list(id),v=videos[id];
  const opt=(name,body)=>`<div class="sheetHead"><h2>${esc(name)}</h2>${ib('dismiss','close','Đóng')}</div>${body}`;
  const confirm=(name,msg,act,label)=>opt(name,note(msg)+`<div class="confirm">${link('dismiss','Huỷ')}${btn(act,label,'','destructive')}</div>`);
  const checked=(act,label,on)=>btn(act,label,'','row',`<i class="box ${on?'on':''}">${on?icon('check',17):''}</i>`);
  const nameForm=(label,val,act)=>opt(label,field('entry',label,val)+primary(act,'Lưu','check'));
  switch(t){
    case 'demos':return opt('Các màn xem thử',Object.entries(demos).map(([key,label])=>row('demo:'+key,label)).join(''));
    case 'groupsFilter':return opt('Lọc theo nhóm',optionsRows(['Tất cả nhóm',...groups.map(g=>g.name)],[0,...groups.map(g=>g.id)].indexOf(route.group),'chooseGroup')+row('groups','Quản lý nhóm','group'));
    case 'sortChannels':return opt('Sắp xếp kênh',optionsRows(chanSort,route.sort,'chooseSort'));
    case 'feedOptions':return opt('Lọc và sắp xếp',optionsRows(['Mới nhất','Cũ nhất'],+route.old,'feedSort')+feedFilters.map((f,i)=>checked('feedCheck:'+i,f,route.filters.includes(i))).join('')+primary('dismiss','Xong','check'));
    case 'channelMenu':return opt(c.name,btn('subscribe:'+id,c.sub?'Bỏ đăng ký':'Đăng ký','close')+row('assign:'+id,'Thêm vào nhóm','group')+btn('bell:'+id,c.bell?'Tắt thông báo':'Bật thông báo',c.bell?'mute':'bell')+btn('shareChannel:'+id,'Chia sẻ','share'));
    case 'assign':return opt('Thêm vào nhóm',note(c.name)+groups.map(g=>checked('membership:'+g.id,esc(g.name),g.ids.includes(id))).join('')+link('newGroupFor:'+id,'Tạo nhóm','plus')+primary('dismiss','Xong'));
    case 'groupMenu':return opt(g.name,row('members:'+id,'Chọn kênh','group')+row('renameGroup:'+id,'Đổi tên nhóm','edit')+btn('deleteGroup:'+id,'Xoá nhóm','trash','row danger'));
    case 'members':return opt('Chọn kênh cho '+g.name,active().map(c=>checked('member:'+c.id,c.name,g.ids.includes(c.id))).join('')+primary('dismiss','Xong'));
    case 'newGroup':case 'newGroupFor':case 'renameGroup':return nameForm(t==='renameGroup'?'Đổi tên nhóm':'Tên nhóm',t==='renameGroup'?g.name:'','saveGroup');
    case 'historyMenu':return opt('Tuỳ chọn lịch sử',btn('clearHistory','Xoá tất cả lịch sử','trash','row danger'));
    case 'clearHistory':return confirm('Xoá tất cả lịch sử?','Toàn bộ lịch sử video, tiến độ xem và playlist đã mở sẽ bị xoá'+(account?' trên mọi thiết bị đồng bộ':' trên máy này')+'. Playlist đã lưu vẫn được giữ. Không thể hoàn tác.','confirmHistory','Xoá tất cả');
    case 'listSort':return opt('Sắp xếp playlist',optionsRows(['Mới nhất','A–Z'],listOrder,'orderLists'));
    case 'listMenu':return opt(l.name,l.own?row('renameList:'+id,'Đổi tên playlist','edit')+btn('deleteList:'+id,'Xoá playlist','trash','row danger'):btn('saveList:'+id,l.saved?'Bỏ lưu playlist':'Lưu playlist','bookmark'));
    case 'deleteList':return confirm('Xoá playlist?','Playlist “'+esc(l.name)+'” sẽ bị xoá. Video gốc vẫn được giữ.','confirmList:'+id,'Xoá playlist');
    case 'newList':case 'newListFor':case 'renameList':return nameForm(t==='renameList'?'Đổi tên playlist':'Tên playlist',t==='renameList'?l.name:'','saveListName');
    case 'region':return opt('Khu vực thịnh hành',optionsRows(regions,regions.indexOf(region),'chooseRegion'));
    case 'videoMenu':return opt(v.title,btn('enqueue:'+id,'Thêm vào danh sách phát tiếp','list')+btn('playNext:'+id,'Phát tiếp theo','skip')+btn('save:'+id,'Lưu vào playlist','bookmark')+btn('download:'+id,'Tải về','download')+btn('shareVideo:'+id,'Chia sẻ','share')+btn('watched:'+id,'Đánh dấu đã xem','check')+btn('ignore:'+id,'Không quan tâm','close'));
    case 'save':return opt('Lưu vào playlist',checked('saveLater','Xem sau',later.includes(id))+lists.filter(l=>l.own).map(l=>checked('saveVideo:'+l.id,esc(l.name),l.ids.includes(id))).join('')+link('newListFor:'+id,'Tạo playlist','plus')+primary('dismiss','Xong'));
    case 'download':return opt('Chọn chất lượng tải về',note(v.title)+options.quality.slice(2).map((q,i)=>btn('startDownload:'+(i+2),q,'download')).join(''));
    case 'shareVideo':case 'shareChannel':return opt('Chia sẻ',note(t==='shareVideo'?v.title:c.name)+field('share','Liên kết mẫu','https://gentube.example/'+(t==='shareVideo'?'video/':'kenh/')+id)+primary('copy','Sao chép liên kết','share'));
    case 'playOptions':return opt('Tuỳ chọn phát',Object.entries(options).map(([key,arr])=>row('option:'+key,arr[0],'',arr[playback[key]])).join('')+toggle('repeat','Lặp lại video')+btn('pip','Hình trong hình','pip'));
    case 'option':return opt(options[id][0],optionsRows(options[id].slice(1),playback[id]-1,'chooseOption'));

    case 'chapters':return opt('Mục lục',chapterRows());
    case 'queue':{
      const playlist=currentList();
      return playlist?opt('Danh sách',note(esc(playlist.name))+episodeRows(playlist)):
        opt('Tiếp theo',queue.map((id,i)=>btn('queued:'+i,videos[id].title,'play')).join('')+link('queueMore','Tìm thêm video','plus'));
    }
    case 'camera':return opt('Chụp ảnh',`<div class="bigCover">${artwork(current)}</div>`+note('Khung hình lúc '+time(id))+primary('capture','Lưu ảnh','download'));
    case 'description':return opt('Mô tả',note(videos[current].title)+note('Cùng '+names[videos[current].c]+' khám phá những điều thú vị trong tập hôm nay. Cảm ơn bạn đã theo dõi!')+(chapters().length?row('chapters','Mục lục','segments'):''));

    case 'comments':return opt('Bình luận',title('Minh Anh')+note('Thích nhất đoạn cuối, xem lại mấy lần vẫn hay.')+title('Hải Đăng')+note('Mong chờ tập tiếp theo!')+title('Mai Chi')+note('Cảm ơn bạn đã chia sẻ.'));
    case 'login':return opt(id===1?'Tài khoản GenTube':'Piped',note('Dùng tài khoản mẫu để thử. Không nhập mật khẩu thật.')+field('host','Địa chỉ máy chủ',id===1?'gentube-sync.tientv.xyz':'piped.example')+field('username','Tên đăng nhập',username||'Tiên')+field('password','Mật khẩu mẫu','matkhaumau','password')+primary('register',id===1?'Đăng nhập':'Kết nối')+(id===1?link('register','Đăng ký'):''));
    case 'server':return nameForm('Địa chỉ máy chủ',server,'saveServer');
    case 'logout':return sync.pending?opt('Đăng xuất?',note('Còn '+sync.pending+' thay đổi chưa gửi lên máy chủ. Đăng xuất bây giờ sẽ bỏ các thay đổi này.')+primary('waitSync','Đợi gửi xong')+'<div class="confirm">'+link('dismiss','Huỷ')+btn('confirmLogout','Đăng xuất','','destructive')+'</div>'):confirm('Đăng xuất?','Thiết bị này sẽ ngừng đồng bộ.','confirmLogout','Đăng xuất');
    case 'deleteAccount':return confirm('Xoá tài khoản?','Tài khoản và dữ liệu trên máy chủ sẽ bị xoá vĩnh viễn. Không thể hoàn tác.','confirmDelete','Xoá tài khoản');
    case 'import':case 'restore':return opt(t==='import'?'Nhập danh sách đăng ký':'Khôi phục bản sao lưu',note('Tệp mẫu có 40 kênh đăng ký. Các kênh hiện có sẽ được giữ lại.')+primary('confirmImport','Dùng tệp mẫu','download'));
  }
}
function render(keep=true){
  const main=$('#content'),top=keep?main.scrollTop:0,scrolls=keep?[...main.querySelectorAll('.rail,.chips,.tabs')].map(n=>n.scrollLeft):[];
  const p=route.page,isPlayer=['audio','player'].includes(p);
  $('#head').innerHTML=makeHeader();
  main.innerHTML=pageBody();
  $('#phone').classList.toggle('full',full);
  const base=[...stack,route].reverse().find(r=>roots[r.page])?.page||'subs';
  $('#nav').innerHTML=isPlayer||p==='welcome'?'':Object.keys(roots).filter(k=>k!=='trend'||prefs.trend).map(k=>btn(k,roots[k][0],roots[k][1],base===k?'current':'')).join('');
  $('#mini').innerHTML=current!==null&&!isPlayer&&p!=='welcome'?`<div class="mini ${pip?'floating':''}"><button class="reopen" data-act="reopen">${artwork(current)}<span>${esc(videos[current].title)}</span></button>${ib('togglePlay',playing?'pause':'play',playing?'Tạm dừng':'Phát')}${ib('stop','close','Đóng trình phát')}</div>`:'';
  main.scrollTop=top;
  [...main.querySelectorAll('.rail,.chips,.tabs')].forEach((n,i)=>n.scrollLeft=scrolls[i]||0);
  renderTools();
  document.body.classList.toggle('dark',prefs.dark);
  renderSheet();
}
function renderSheet(){
  const old=$('.sheet')?.scrollTop||0;
  $('#overlay').innerHTML=sheet?`<div class="shade" data-act="dismiss"></div><section class="sheet" role="dialog" aria-modal="true"><div class="handle"></div>${sheetPage()}</section>`:'';
  if(sheet)$('.sheet').scrollTop=old;
  for(const id of ['head','content','nav','mini'])$('#'+id).inert=!!sheet;
}
function openSheet(type,id){
  sheet={type,id};renderSheet();$('.sheet').scrollTop=0;
  const selected=$('.episodeList .accent');
  if(selected)selected.parentElement.scrollTop=selected.offsetTop-selected.parentElement.clientHeight/2;
  const entry=$('#entry');if(entry){entry.focus();entry.select();}
}
function dismiss(){sheet=null;renderSheet();}
function message(text,fn=null){
  clearTimeout(toastTimer);undo=fn;
  $('#snack').innerHTML=`<span>${esc(text)}</span>${fn?link('undo','Hoàn tác'):''}`;
  toastTimer=setTimeout(hideMessage,fn?5500:2600);
}
function hideMessage(){clearTimeout(toastTimer);$('#snack').innerHTML='';undo=null;}
function fresh(page,id){
  return {page,id,tab:0,q:'',group:0,filters:[],old:false,sort:0,filter:0};
}
function navigate(page,id){
  hideMessage();sheet=null;full=false;
  if(roots[page])stack=[];
  else stack.push({...route,scroll:$('#content').scrollTop});
  route=fresh(page,id);render(false);
  if(page==='search')$('#query').focus();
}
function back(){
  if(sheet){dismiss();return;}
  if(full){full=false;render();return;}
  hideMessage();route=stack.pop()||fresh('subs');
  if(route.group&&!group(route.group))route.group=0;
  if(route.page==='list'&&!list(route.id)){back();return;}
  if(['player','audio'].includes(route.page)&&current===null){back();return;}
  render(false);$('#content').scrollTop=route.scroll||0;
}
function demo(page){
  if(!hashPages.includes(page))page='subs';
  if(page==='welcome'){tour(5);return;}
  stack=[];sheet=null;full=false;route=fresh('subs');hideMessage();
  if(page==='channels')route.tab=1;
  else if(page==='history'||page==='downloads'){route=fresh('library');navigate(page);return;}
  else if(page==='player'||page==='audio'){start(0,page);return;}
  else if(page!=='subs'){navigate(page,page==='channel'?0:undefined);return;}
  render(false);
}
function flip(arr,id){const i=arr.indexOf(id);if(i===-1)arr.push(id);else arr.splice(i,1);}
function remember(id,p){
  historyItems=[{id,day:0,progress:p},...historyItems.filter(h=>h.id!==id)];
}
function playEpisode(listId,id,seconds=0){
  queue=[];
  start(id,route.page==='audio'?'audio':'player',listId,seconds);
}
function start(id,page='player',listId=null,seconds){
  const old=progress(id);
  current=id;playing=true;pip=false;playingList=listId;
  queue=queue.filter(i=>i!==id);
  position=seconds??(old>=1?0:Math.round(old*videos[id].length));
  resumeAt=position;
  remember(id,Math.max(.001,position/videos[id].length));
  const l=currentList();
  if(l)l.resume={id,seconds:position};
  recordChange();
  if(!['player','audio'].includes(page)){sheet=null;render();return;}
  if(['player','audio'].includes(route.page)){route=fresh(page);sheet=null;render(false);}
  else navigate(page);
  if(!l&&prefs.sponsor&&videos[id].length>60&&position===0){
    position=10;updateTime();
    message('SponsorBlock đã bỏ qua 10 giây',()=>{position=0;updateTime();});
  }
}
function updateTime(){
  if(current===null)return;
  const len=videos[current].length;
  position=Math.max(0,Math.min(len,position));
  const entry=historyItems.find(h=>h.id===current);
  if(entry)entry.progress=position/len;
  const l=currentList();
  if(entry&&l)l.resume={id:current,seconds:position};
  if($('#seek')){$('#seek').value=position;$('#seek').style.setProperty('--pc',100*position/len+'%');$('#elapsed').textContent=time(position);}
  if(l&&route.page==='list'&&route.id===l.id){
    document.querySelectorAll('.episode .track i').forEach(el=>el.style.width=100*position/len+'%');
    document.querySelectorAll('.episode time').forEach(el=>el.textContent=time(position));
    if(position>=len)render();
  }
}
function nextVideo(){
  if(current===null)return;
  const l=currentList(),id=l?l.ids[l.ids.indexOf(current)+1]:queue.shift()??(current+1)%videos.length;
  if(id===undefined){playing=false;render();message('Đã hết playlist');return;}
  start(id,route.page,l?.id??null,l?0:undefined);
}
function rememberQuery(){
  const q=route.q.trim();if(q)queries=[q,...queries.filter(x=>x!==q)].slice(0,10);
}
function refreshQuery(focus=true){
  // Giữ nguyên ô nhập để bộ gõ tiếng Việt và bàn phím ảo không mất tiêu điểm.
  const input=$('#query');
  if(input.value!==route.q)input.value=route.q;
  $('#content').innerHTML=pageBody();$('#content').scrollTop=0;
  if(focus)input.focus();else input.blur();
}
function toggleSubscription(id){
  const c=channels[id],old=c.order;
  c.sub=!c.sub;if(c.sub)c.order=++nextId;
  recordChange();sheet=null;render();
  message(c.sub?'Đã đăng ký '+c.name:'Đã bỏ đăng ký '+c.name,()=>{c.sub=!c.sub;c.order=old;recordChange();render();});
}
function act(command,button){
  const [a,arg]=command.split(':'),id=arg===undefined?undefined:/^\d+$/.test(arg)?Number(arg):arg;
  const sid=sheet?.id,type=sheet?.type;
  const value=()=>$('#entry').value.trim();
  const done=(msg,fn)=>{sheet=null;render();if(msg)message(msg,fn);};
  const filterDone=()=>{sheet=null;render(false);};
  if(toolAction(a,id))return;
  if(roots[a]){navigate(a);return;}
  if(['history','settings','later','downloads','groups','channel','search','welcome'].includes(a)){
    if(route.page==='search')rememberQuery();
    navigate(a,id);return;
  }
  switch(a){
    case 'tip':message(id);break;
    case 'camera':openSheet('camera',position);break;
    case 'capture':done('Đã lưu ảnh mẫu');break;
    case 'back':back();break;
    case 'demo':demo(id);break;
    case 'dismiss':dismiss();break;
    case 'undo':{const fn=undo;hideMessage();fn?.();break;}
    case 'theme':case 'toggle':{
      const key=a==='theme'?'dark':id;prefs[key]=!prefs[key];
      if(key==='dark'){
        document.body.classList.toggle('dark',prefs.dark);
        if(!sheet)render();
        else renderTools();
      }else render();
      break;
    }
    case 'channels':navigate('subs');route.tab=1;render(false);break;
    case 'tab':
      route.tab=id;route.q='';route.filter=0;render(false);
      if(route.page==='subs'&&id===1)$('#query').focus();
      if(route.page==='channel')$('.tabs .active')?.scrollIntoView({block:'nearest',inline:'nearest'});break;
    case 'filter':route.filter=id;route.sent=true;render(false);$('.chips .selected')?.scrollIntoView({block:'nearest',inline:'nearest'});break;
    case 'clear':route.q='';route.sent=false;refreshQuery();break;
    case 'resetFilters':Object.assign(route,{q:'',filter:0,group:0,filters:[],old:false});filterDone();break;
    case 'chooseGroup':route.group=id?groups[id-1].id:0;filterDone();break;
    case 'chooseSort':route.sort=id;filterDone();break;
    case 'feedSort':route.old=!!id;render(false);break;
    case 'feedCheck':flip(route.filters,id);render(false);break;
    case 'subscribe':toggleSubscription(id);break;
    case 'bell':channels[id].bell=!channels[id].bell;done(channels[id].bell?'Đã bật thông báo cho kênh':'Đã tắt thông báo cho kênh');break;
    case 'member':flip(group(sid).ids,id);render();break;
    case 'membership':flip(group(id).ids,sid);render();break;
    case 'saveGroup':{
      const name=value();if(!name)return message('Nhập tên nhóm');
      if(groups.some(g=>norm(g.name)===norm(name)&&(type!=='renameGroup'||g.id!==sid)))return message('Tên nhóm đã có');
      if(type==='renameGroup'){group(sid).name=name;done('Đã đổi tên nhóm');}
      else{const g={id:++nextId,name,ids:type==='newGroupFor'?[sid]:[]};groups.push(g);done('Đã tạo nhóm');if(type==='newGroup')openSheet('members',g.id);}
      break;
    }
    case 'deleteGroup':{
      const index=groups.findIndex(g=>g.id===id),[g]=groups.splice(index,1);
      if(route.group===id)route.group=0;
      done('Đã xoá nhóm, vẫn giữ đăng ký',()=>{groups.splice(index,0,g);render();});break;
    }
    case 'continue':navigate('history');route.filter=1;render(false);break;
    case 'removeHistory':case 'removeRecent':{
      const arr=a==='removeHistory'?historyItems:recent;
      const index=arr.findIndex(item=>(item.id??item)===id),[item]=arr.splice(index,1);
      const removed=lists.filter(l=>a==='removeHistory'&&l.resume?.id===id).map(l=>[l,l.resume]);
      removed.forEach(([l])=>delete l.resume);recordChange();
      done('Đã xoá khỏi lịch sử',()=>{arr.splice(index,0,item);removed.forEach(([l,r])=>l.resume=r);recordChange();render();});break;
    }
    case 'confirmHistory':historyItems=[];recent=[];lists.forEach(l=>delete l.resume);recordChange();route.q='';route.filter=0;done('Đã xoá tất cả lịch sử');break;
    case 'playHistory':queue=historyResults().map(h=>h.id);start(queue.shift());break;
    case 'list':if(route.page==='search')rememberQuery();recent=[id,...recent.filter(x=>x!==id)];navigate('list',id);break;
    case 'orderLists':listOrder=id;done();break;
    case 'saveListName':{
      const name=value();if(!name)return message('Nhập tên playlist');
      if(type==='renameList')list(sid).name=name;
      else lists.push({id:++nextId,name,own:true,ids:type==='newListFor'?[sid]:[]});
      if(route.page==='blank')route.page='library';
      recordChange();done(type==='renameList'?'Đã đổi tên playlist':'Đã tạo playlist');break;
    }
    case 'confirmList':lists=lists.filter(l=>l.id!==id);recent=recent.filter(i=>i!==id);recordChange();sheet=null;if(route.page==='list')back();else render();message('Đã xoá playlist');break;
    case 'saveList':list(id).saved=!list(id).saved;recordChange();done(list(id).saved?'Đã đánh dấu playlist':'Đã bỏ đánh dấu');break;
    case 'playList':playEpisode(route.id,list(route.id).ids[0]);break;
    case 'resume':{
      const r=resumeFor(list(route.id));if(r)playEpisode(route.id,r.id,r.seconds);break;
    }
    case 'episode':{
      const r=resumeFor(list(route.id));playEpisode(route.id,id,r?.id===id?r.seconds:0);break;
    }
    case 'jump':playEpisode(playingList,id,id===current?position:0);break;
    case 'saveLater':flip(later,sid);recordChange();render();break;
    case 'saveVideo':{
      const l=list(id);flip(l.ids,sid);
      if(l.resume?.id===sid&&!l.ids.includes(sid))delete l.resume;
      recordChange();render();break;
    }
    case 'chooseRegion':region=regions[id];done('Khu vực · '+region);break;
    case 'removeQuery':queries.splice(id,1);render();break;
    case 'query':case 'suggest':route.q=a==='query'?queries[id]:button.textContent;route.sent=true;route.filter=0;rememberQuery();refreshQuery(false);break;
    case 'play':if(route.page==='search')rememberQuery();start(id);break;
    case 'togglePlay':playing=!playing;render();break;
    case 'nextVideo':nextVideo();break;
    case 'rewind':position-=10;updateTime();message('Lùi 10 giây');break;
    case 'full':full=!full;render(false);break;
    case 'minimize':case 'pip':sheet=null;pip=a==='pip';full=false;back();if(['player','audio'].includes(route.page))navigate('home');break;
    case 'stop':current=null;playing=false;pip=false;render();break;
    case 'reopen':pip=false;navigate('player');break;
    case 'audio':case 'videoMode':route.page=a==='audio'?'audio':'player';render(false);break;
    case 'like':case 'dislike':videos[current].vote=videos[current].vote===a?'':a;render();break;
    case 'chapter':position=chapters()[id].start;updateTime();dismiss();message(chapters()[id].name);break;
    case 'chooseOption':
      playback[sid]=id+1;
      if(sid==='sleep')sleepAt=id?Date.now()+parseInt(options.sleep[id+1])*60000:0;
      done(options[sid][0]+' · '+options[sid][id+1]);break;
    case 'queueMore':navigate('search');break;
    case 'queued':start(queue.splice(id,1)[0],route.page==='audio'?'audio':'player');break;
    case 'enqueue':case 'playNext':
      queue=queue.filter(i=>i!==id);
      if(a==='playNext')queue.unshift(id);else queue.push(id);
      done(a==='playNext'?'Sẽ phát tiếp theo':'Đã thêm vào danh sách phát tiếp');break;
    case 'watched':remember(id,1);if(route.page==='list')list(route.id).resume={id,seconds:videos[id].length};recordChange();done('Đã đánh dấu đã xem');break;
    case 'ignore':if(!hidden.includes(id))hidden.push(id);done('Đã ẩn khỏi bảng tin',()=>{hidden=hidden.filter(i=>i!==id);render();});break;
    case 'copy':{
      const input=$('#share');input.select();
      try{if(document.execCommand('copy')){dismiss();message('Đã sao chép liên kết mẫu');break;}}catch{}
      message('Đã chọn liên kết. Hãy sao chép thủ công.');break;
    }
    case 'startDownload':downloads=downloads.filter(d=>d.id!==sid);downloads.unshift({id:sid,p:0,q:options.quality[id],paused:false});done('Đã bắt đầu tải · '+options.quality[id]);break;
    case 'pauseDownload':{const d=downloads.find(d=>d.id===id);d.paused=!d.paused;render();break;}
    case 'cancelDownload':{const d=downloads.find(d=>d.id===id);downloads=downloads.filter(x=>x!==d);done(d.p===100?'Đã xoá bản tải về':'Đã huỷ tải',()=>{downloads.unshift(d);render();});break;}
    case 'mode':
      if(route.page==='welcome'){route.mode=id;render();}
      else chooseStorage(id);
      break;
    case 'proceed':chooseStorage(route.mode??0);break;
    case 'register':{
      const name=$('#username').value.trim(),host=$('#host').value.trim();
      if(!name||!host)return message('Nhập tên và địa chỉ máy chủ');
      if($('#password').value.length<8)return message('Mật khẩu cần ít nhất 8 ký tự');
      username=name;server=host;account=sid===1?'GenTube':'Piped';sync.expired=false;
      if(sync.pending)sendChanges();else finishSync();
      if(route.page==='welcome')navigate('home');else done();
      message('Đã kết nối tài khoản mẫu');break;
    }
    case 'saveServer':if(!value())return message('Nhập địa chỉ máy chủ');server=value();done('Đã lưu địa chỉ máy chủ');break;
    case 'confirmLogout':case 'confirmDelete':
      endSession();
      if(route.page==='welcome')navigate('home');
      else done(a==='confirmDelete'?'Đã xoá tài khoản mẫu':'Đã đăng xuất');
      break;
    case 'waitSync':dismiss();sendChanges();break;
    case 'sync':
      if(sync.expired)openSheet('login',storageMode());
      else if(sync.online)sendChanges();
      else message('Sẽ tự đồng bộ khi máy chủ hoạt động trở lại');
      break;
    case 'export':message('Đã tạo bản sao lưu mẫu');break;
    case 'confirmImport':channels.forEach(c=>c.sub=true);recordChange();navigate('subs');message('Đã nhập 40 kênh mẫu');break;
    default:openSheet(a,id);
  }
}
let holdTimer,press,held=false,lastTap=0;
document.addEventListener('pointerdown',e=>{
  held=false;clearTimeout(holdTimer);
  const item=e.target.closest('[data-hold]');
  const s=e.target.closest('.sheet');
  press={x:e.clientX,y:e.clientY,swipe:s&&(!s.scrollTop||e.target.closest('.handle,.sheetHead'))};
  if(item&&e.button===0&&!e.target.closest('.ib'))holdTimer=setTimeout(()=>{held=true;act(item.dataset.hold);},520);
});
document.addEventListener('pointermove',e=>{
  if(press&&Math.hypot(e.clientX-press.x,e.clientY-press.y)>10)clearTimeout(holdTimer);
});
document.addEventListener('pointerup',e=>{
  clearTimeout(holdTimer);
  if(press?.swipe&&sheet&&e.clientY-press.y>66){dismiss();held=true;}
  press=null;
});
document.addEventListener('pointercancel',()=>{clearTimeout(holdTimer);press=null;});
document.addEventListener('contextmenu',e=>{
  const item=e.target.closest('[data-hold]');if(item){e.preventDefault();clearTimeout(holdTimer);if(!held)act(item.dataset.hold);}
});
document.addEventListener('click',e=>{
  if(held){held=false;e.preventDefault();return;}
  const b=e.target.closest('[data-act]');
  if(b){act(b.dataset.act,b);return;}
  const picture=e.target.closest('#picture');
  if(picture){
    const now=Date.now();
    if(now-lastTap<340){
      const rect=picture.getBoundingClientRect(),delta=e.clientX-rect.left>rect.width/2?10:-10;
      position+=delta;updateTime();message(delta>0?'Tua 10 giây':'Lùi 10 giây');lastTap=0;
    }else lastTap=now;
  }
});
document.addEventListener('input',e=>{
  if(e.target.id==='query'&&!e.isComposing){route.q=e.target.value;route.sent=false;refreshQuery();}
  if(e.target.id==='seek'){position=+e.target.value;updateTime();}
});
document.addEventListener('compositionend',e=>{
  if(e.target.id==='query'){route.q=e.target.value;route.sent=false;refreshQuery();}
});
document.addEventListener('keydown',e=>{
  if(e.key==='Escape'){back();return;}
  if(e.key==='Enter'&&e.target.id==='query'&&!e.isComposing){
    route.sent=true;if(route.page==='search')rememberQuery();refreshQuery(false);
  }
  if(e.key==='Enter'&&e.target.id==='entry')$('.sheet .primary')?.click();
  if(e.key==='Tab'&&sheet){
    const items=[...document.querySelectorAll('.sheet button,.sheet input')],first=items[0],last=items.at(-1);
    if(!items.includes(document.activeElement)||(!e.shiftKey&&document.activeElement===last)||(e.shiftKey&&document.activeElement===first)){
      e.preventDefault();(e.shiftKey?last:first).focus();
    }
  }
});
setInterval(()=>{
  if(playing&&current!==null&&!['queue','chapters','camera'].includes(sheet?.type)){
    if(sleepAt&&Date.now()>=sleepAt){sleepAt=0;playing=false;playback.sleep=1;render();message('Đã dừng theo hẹn giờ');return;}
    position+=parseFloat(options.speed[playback.speed].replace(',','.'));updateTime();
    if(position>=videos[current].length){
      if(prefs.repeat)position=0;
      else if(prefs.autoplay||queue.length||currentList())nextVideo();
      else{playing=false;position=0;render();}
    }
  }
  if(route.page==='downloads'&&!sheet)downloads.filter(d=>d.p<100&&!d.paused).forEach(d=>{
    d.p=Math.min(100,d.p+2);
    if(d.p===100){render();message('Đã tải xong video');}
    else{$('#progress'+d.id).value=d.p;$('#percent'+d.id).textContent=d.p+'% · '+d.q;}
  });
},1000);

