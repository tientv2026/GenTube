const steps=[
  ['Playlist đang xem dở','Bấm Xem tiếp để mở tập 12 từ 23:14.','playlist.jpg'],
  ['Xem tiếp từ 23:14','Nhìn vạch đỏ và thời điểm dưới tên tập.','trinh-phat.jpg'],
  ['Các nút khi xem video','Thử Mục lục, Danh sách và năm nút dưới tên video.','trinh-phat.jpg'],
  ['Video không có mốc','Chỉ còn Tiếp theo. Chọn hết ba video để nút này ẩn đi.'],
  ['Chọn cách lưu','Chọn một thẻ, rồi bấm Tiếp tục để thử.','chao-mung-light.png'],
  ['Khi máy chủ mất điện','Bấm Đăng ký và nhìn số thay đổi chờ gửi tăng lên.'],
  ['Khi có điện lại','Chờ một chút để thấy số về 0 và giờ đồng bộ mới.','tai-khoan-dong-bo.jpg'],
  ['Đăng xuất khi chưa gửi','Thử Đợi gửi xong, rồi bật lại máy chủ.']
];
let step=1,narrow=false,red=true;
document.body.classList.add('red'); // nút chính đỏ như trong app
const sync={online:true,expired:false,pending:0,last:clock(),timer:null};
function clock(){
  return new Date().toLocaleTimeString('vi-VN',{hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false});
}
function snapshot(){
  return structuredClone({channels,historyItems,lists,recent,later});
}
let synced=snapshot();
function syncLabel(){
  if(sync.expired)return 'Cần đăng nhập lại';
  if(sync.timer)return sync.pending?`Đang gửi ${sync.pending} thay đổi…`:'Đang đồng bộ…';
  if(sync.pending)return `Đang chờ gửi ${sync.pending} thay đổi · Máy chủ chưa phản hồi`;
  return 'Đã đồng bộ lúc '+sync.last;
}
function refreshSync(){
  renderTools();
  const status=$('#syncLabel');
  if(status)status.textContent=syncLabel();
  const action=$('#syncAction');
  if(action)action.textContent=sync.expired?'Đăng nhập lại':'Đồng bộ ngay';
  if(sheet?.type==='logout')renderSheet();
}
function stopSync(){
  clearTimeout(sync.timer);
  sync.timer=null;
}
function finishSync(){
  stopSync();
  synced=snapshot();
  sync.pending=0;
  sync.last=clock();
  refreshSync();
}
function sendChanges(){
  if(sync.timer||!account||sync.expired||!sync.online)return;
  sync.timer=setTimeout(finishSync,1500);
  refreshSync();
}
function recordChange(){
  if(!account)return;
  if(sync.online&&!sync.expired&&!sync.timer){finishSync();return;}
  sync.pending++;
  refreshSync();
}
function power(online){
  if(!online&&sync.online&&!sync.pending&&!sync.expired)synced=snapshot();
  if(!online)stopSync();
  sync.online=online;
  if(online)sendChanges();
  refreshSync();
}
function endSession(){
  stopSync();
  if(sync.pending){
    const data=structuredClone(synced);
    data.channels.forEach((c,i)=>Object.assign(channels[i],c));
    ({historyItems,lists,recent,later}=data);
    current=null;playing=false;playingList=null;queue=[];
  }
  sync.pending=0;sync.expired=false;account='';username='';
  hideMessage();
}
function renderTools(){
  const pair=(name,act,labels,index)=>`<div class="seg" role="group" aria-label="${name}">${labels.map((label,i)=>`<button data-act="${act}:${i}" aria-pressed="${i===index}">${label}</button>`).join('')}</div>`;
  const tools=$('#tools'),scroll=tools.scrollTop;
  tools.innerHTML=`<section class="tour">
    <div class="toolTitle"><h2>Xem lần lượt</h2><button class="allScreens" data-act="demos">${icon('grid',16)} Mọi màn hình</button></div>
    <ol>${steps.map(([label,hint,ref],i)=>`<li class="${step===i+1?'chosen':''}">
      <button data-act="step:${i+1}" ${step===i+1?'aria-current="step"':''}><b>${i+1}</b>${label}</button>
      ${ref?`<a href="../ref-current/dot-3/${ref}" target="_blank" rel="noopener" title="Ảnh app bây giờ" aria-label="Ảnh app bây giờ · ${label}">${icon('camera',17)}</a>`:''}
    </li>`).join('')}</ol>
    <p id="hint" aria-live="polite">${steps[step-1][1]}</p>
    <small>${icon('camera',15)} Xem ảnh app bây giờ</small>
  </section>
  <section class="power">
    <div class="toolTitle"><h3>Máy chủ GenTube</h3><i class="light ${sync.online?'on':''}"></i></div>
    ${pair('Máy chủ GenTube','power',['Đang chạy','Mất điện'],sync.online?0:1)}
    <div class="counter" aria-live="polite">Thay đổi chờ gửi: <strong id="pending">${sync.pending}</strong></div>
    <div class="toolTitle"><button class="toolLink" data-act="accountPage">Tài khoản và đồng bộ</button>
      <button class="toolLink" data-act="expire" ${!account?'disabled':''}>Hết phiên đăng nhập</button></div>
  </section>
  <section class="display">
    <div>Giao diện ${pair('Giao diện','appearance',['Sáng','Tối'],+prefs.dark)}</div>
    <div>Nút chính ${pair('Nút chính','color',['Đen','Đỏ'],+red)}</div>
    <div>Khung máy ${pair('Khung máy','width',['390 dp','360 dp'],+narrow)}</div>
  </section>`;
  tools.scrollTop=scroll;
}
function openAccount(){
  stack=[fresh('subs'),fresh('settings')];route=fresh('settings',5);
  sheet=null;full=false;hideMessage();render(false);
}
function tour(n){
  step=n;
  hideMessage();stopSync();sheet=null;full=false;pip=false;
  playing=false;current=null;playingList=null;queue=[];sleepAt=0;
  stack=[fresh('library')];route=fresh('list',7);
  if(n!==7||!sync.pending){
    account='GenTube';username='Tiên';sync.expired=false;sync.pending=0;
    sync.online=true;
    if(n<=3){
      list(7).resume={id:24,seconds:1394};
      remember(24,1394/videos[24].length);
    }
    if(n===6)channels[9].sub=false;
    synced=snapshot();
  }
  switch(n){
    case 1:render(false);break;
    case 2:playEpisode(7,24,1394);break;
    case 3:playEpisode(7,10,184);break;
    case 4:queue=[13,19,26];start(3,'player',null,62);break;
    case 5:account='';route=fresh('welcome');render(false);break;
    case 6:sync.online=false;route=fresh('channel',9);render(false);break;
    case 7:case 8:
      sync.online=false;sync.expired=false;
      if(!sync.pending){channels[9].sub=!channels[9].sub;recordChange();}
      openAccount();
      if(n===7)power(true);
      else openSheet('logout');
      break;
  }
  $('#phone').scrollIntoView({block:'nearest'});
}
function toolAction(a,id){
  switch(a){
    case 'step':tour(id);break;
    case 'power':power(!id);break;
    case 'accountPage':openAccount();break;
    case 'expire':stopSync();sync.expired=true;openAccount();break;
    case 'width':narrow=!!id;$('#phone').classList.toggle('narrow',narrow);renderTools();break;
    case 'color':red=!!id;document.body.classList.toggle('red',red);renderTools();break;
    case 'appearance':
      prefs.dark=!!id;document.body.classList.toggle('dark',prefs.dark);
      if(route.page==='settings'&&route.id===1&&!sheet)render();
      else renderTools();
      break;
    default:return false;
  }
  return true;
}
function initialize(){
  if(location.hash)demo(location.hash.slice(1));
  else tour(1);
}
window.addEventListener('hashchange',initialize);
initialize();
