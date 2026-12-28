// Hình minh hoạ nội tuyến, không cần phông biểu tượng hay tài nguyên mạng.
const paths = {
  home:'M3 10 12 3l9 7v10a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z',
  subs:'M8 2h8M5 5h14M4 8h16q2 0 2 2v9q0 2-2 2H4q-2 0-2-2v-9q0-2 2-2z M10 12l5 2.5-5 2.5z',
  library:'M3 5v15q0 1 1 1h14M7 3h13q1 0 1 1v12q0 1-1 1H8q-1 0-1-1V4q0-1 1-1M12 7l5 3-5 3z',
  search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6',
  settings:'m10 2-.6 2.3-2 .9-2.2-.9-2 3.5L5 9.5v4.9l-1.8 1.8 2 3.5 2.2-.9 2 .9L10 22h4l.6-2.3 2-.9 2.2.9 2-3.5-1.8-1.8V9.5l1.8-1.7-2-3.5-2.2.9-2-.9L14 2z M15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0',
  down:'m6 9 6 6 6-6',next:'m9 6 6 6-6 6',back:'M20 12H4m7-7-7 7 7 7',
  close:'m6 6 12 12M6 18 18 6',plus:'M12 4v16M4 12h16',check:'m4 12 5 5L20 6',
  sort:'M7 20V4L3 8m4-4 4 4m6-4v16l-4-4m4 4 4-4',
  filter:'M3 7h4m4 0h10M3 17h10m4 0h4M11 7a2 2 0 1 1-4 0 2 2 0 1 1 4 0M17 17a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
  more:'M12 5h.01M12 12h.01M12 19h.01',
  group:'M13 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M2 20v-1a7 5 0 0 1 14 0v1M17 5q5 3 0 6m1 4q4 1 4 5',
  bell:'M4 17h16l-2-4V9A6 6 0 0 0 6 9v4zM10 20q2 2 4 0',
  mute:'M4 17h13M6 13l-2 4M6 9v4M9 4a6 6 0 0 1 9 5v4l2 4M10 20q2 2 4 0M3 3l18 18',
  history:'M3 5v5h5M3 10a9 9 0 1 1 .6 6M12 7v5l4 2',
  clock:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l4 2',
  download:'M12 3v12m-5-5 5 5 5-5M4 15v4q0 2 2 2h12q2 0 2-2v-4',
  bookmark:'M6 3h12v18l-6-4-6 4z',list:'M3 5h18M3 11h11M3 17h8m5-4 6 4-6 4z',
  play:'M6 4v16l14-8z',pause:'M6 4h4v16H6zM14 4h4v16h-4z',
  skip:'M5 5v14l11-7zM19 5v14',full:'M3 9V3h6m6 0h6v6m0 6v6h-6m-6 0H3v-6',
  share:'M9 10l7-4M9 14l7 4M9 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0M22 5a3 3 0 1 1-6 0 3 3 0 1 1 6 0M22 19a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  edit:'M4 16 17 3l4 4L8 20l-5 1zM14 6l4 4',trash:'M3 6h18M9 6V3h6v3m-10 0 1 15h12l1-15M10 10v7m4-7v7',
  sun:'M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1',
  moon:'M20 15A9 9 0 0 1 9 3a9.2 9.2 0 1 0 11 12z',
  help:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M9 9a3 3 0 1 1 5 2.3Q12 13 12 14m0 3h.01',
  grid:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  trending:'m2 17 7-7 4 4 9-10M15 4h7v7',audio:'M3 14v-2a9 9 0 0 1 18 0v2M3 13h5v7H5q-2 0-2-2zM21 13h-5v7h3q2 0 2-2z',
  pip:'M21 9V4H3v16h6m3-8h10v8H12z',like:'M7 10v11H3V10zm0 0 5-8q4 0 2 7h5q3 0 2 4l-2 7H7',
  offline:'M3 3l18 18M2 8q2-2 4-2m4-1q7-1 12 3M5 12q2-2 5-2m5 0 4 2M9 16q3-2 6 0m-3 4h.01',
  shield:'m12 2 9 4v5q0 7-9 11-9-4-9-11V6zM8 12l3 3 5-6',
  user:'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 6 0 0 1 16 0',
  info:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 11v6m0-10v.3'
};
function icon(name,size=22){
  return `<svg class="icon ico-${name}" aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="${['play','pause'].includes(name)?'currentColor':'none'}" stroke="currentColor" stroke-width="${name==='more'?3.7:1.85}" stroke-linecap="round" stroke-linejoin="round"><path d="${paths[name==='dislike'?'like':name]}"/></svg>`;
}
const repeat=(n,fn)=>Array.from({length:n},(_,i)=>fn(i)).join('');
let artId=0;
function avatar(i){
  const bg=['#f5ba64','#93bcb6','#273b47','#f3cbaa','#f2b161','#e37b62','#a8c6d4','#d7be9a'][i%8];
  const shirt=['#253e4e','#ffc252','#b64d35','#223634','#f3ede0'][i%5];
  const hair=['#342424','#191e25','#4a3028','#1c2227'][i%4];
  const face=`<path fill="${hair}" d="M21 78Q9 18 46 16T78 76Z"/><path fill="${shirt}" d="M4 106Q9 77 40 74h20q30 4 36 32"/><path fill="#ee9c70" d="M42 60v17q8 8 16 0V60"/><rect x="29" y="25" width="42" height="45" rx="19" fill="#ffc294"/><path fill="${hair}" d="M24 49Q18 6 56 14Q82 14 76 50L58 32Q44 46 24 49"/><path d="M45 59q5 4 10 0" fill="none" stroke="#692e26" stroke-width="2"/>${i%2?'<path d="M31 47h16q-1 14-14 5zm21 0h16q0 14-14 5z" fill="#182528"/>':'<circle cx="41" cy="50" r="2"/><circle cx="59" cy="50" r="2"/>'}`;
  const designs=[
    '<circle cx="63" cy="33" r="19" fill="#fff1c8"/><path d="M-5 76 32 26 74 75 92 44 110 110H0" fill="#397877"/><path d="m18 45 14-19 16 19-14-7-4 6-5-4" fill="#fff"/><path d="M0 90 30 66 48 71 78 42 105 64v40H0" fill="#143e42"/><path d="M0 93Q40 68 91 91L76 105H0" fill="#91bb77"/>',
    face,
    '<circle cx="50" cy="50" r="32" fill="#10191e" stroke="#f4d28b" stroke-width="3"/><circle cx="50" cy="50" r="21" fill="none" stroke="#58636c" stroke-width="3"/><circle cx="50" cy="50" r="10" fill="#e5804f"/><path d="M78 20 64 54" stroke="#fff4d3" stroke-width="5"/>',
    '<path d="M16 51h68Q79 83 50 83T16 51" fill="#b8402c"/><path d="M22 51q9-22 21 0 8-26 21-4 11-6 14 4" fill="#fff2d5"/><path d="M55 45 70 13M61 46 82 20M30 31q-7-6 0-11M41 33q-7-6 0-11" stroke="#693c30" stroke-width="4" fill="none"/>',
    face,
    '<path fill="#fff2ca" d="M46 42Q9-3 52 12q17 5 4 30 48-37 33 6-6 16-32 5 38 39-3 37-18-3-8-34-41 38-36-5 2-17 36-9"/><circle cx="50" cy="49" r="10" fill="#282c2d"/>',
    face
  ];
  return `<svg class="avatar" viewBox="0 0 100 100" aria-hidden="true"><rect width="100" height="100" fill="${bg}"/>${designs[i%7]}</svg>`;
}
function artwork(i){
  const id='g'+(++artId), kind=i%8;
  const colors=[['#e99876','#ffe3a3'],['#d4a477','#81362b'],['#79b9cf','#f4daae'],['#25414b','#799b97'],['#fca75b','#f2dfad'],['#304e65','#ef9474'],['#f4d8a4','#ba6747'],['#21474d','#7da694']][kind];
  const sun='<circle cx="444" cy="98" r="51" fill="#fff4c6"/>';
  const birds='<path d="M336 71q8-3 14 5 3-10 13-10m-43 23q6-1 9 4 3-6 9-6m27-38 7 3 6-6" fill="none" stroke="#493d35" stroke-width="2.3"/>';
  const ridge=(y,h,c,seed)=>`<path fill="${c}" d="M0 370 ${repeat(65,j=>'L'+j*10+' '+(y+h*(.52*Math.sin(j/8+seed)+.27*Math.cos(j/3+seed)+.12*Math.sin(j/1.5)+.06*Math.cos(j*7))).toFixed(1))} V370Z"/>`;
  const pine=(x,y,s,c)=>`<path transform="translate(${x} ${y}) scale(${s})" fill="${c}" d="M0 0l-10 23h4l-9 14h5l-9 17H-2v8h4v-8h17L10 37h5L6 23h4Z"/>`;
  const landscape=()=>sun+birds+
    '<path d="M0 105h236l-66-5-22-7-37 1-20-7-43 8H0M425 132h215v-15l-80 2-11 6-85 3" fill="#fff3d5" opacity=".56"/>'+
    ridge(165,74,'#ce8565',.8)+ridge(190,78,'#996957',4.3)+ridge(218,98,'#456565',-.9)+ridge(230,74,'#285455',-.8)+
    '<path fill="#92a95b" d="M0 245Q60 195 190 239T441 237T650 211V370H0"/>'+
    repeat(10,j=>`<path d="M-10 ${235+j*13}Q95 ${201+j*11} 226 ${262+j*11}T500 ${220+j*15}Q565 ${188+j*17} 650 ${214+j*15}" fill="none" stroke="${['#d6bd5c','#677f46','#b9b950'][j%3]}" stroke-width="${j+5}"/>`)+
    '<path d="M0 289Q132 220 278 288T650 262V370H0" fill="#245447"/>'+
    repeat(6,j=>`<path d="M-10 ${292+j*18}Q135 ${220+j*13} 310 ${300+j*14}T650 ${254+j*8}" stroke="#729247" stroke-width="7" fill="none"/>`)+
    '<path d="M310 367Q380 330 302 312T235 281Q251 268 329 259Q247 277 256 285T340 310Q422 330 365 366" fill="#f4be72"/><path d="M449 246v-26h51v26" fill="#ffde98"/><path d="M470 246v-25h30v25" fill="#985a35"/><path d="m439 224 18-22h32l22 22h-40l-14-15-11 15" fill="#622e24"/><path d="M456 246v-13h8v13" fill="#4d3527"/>'+
    repeat(19,j=>pine(505+8*j,198-44*Math.sin(j*4)-j*1.9,.69+j/22,'#173f39'))+repeat(14,j=>pine(j*9-14,164+4*j+Math.sin(j*9)*35,2-j/13,'#113937'))+
    '<path d="M0 270Q117 271 222 360H0M640 243Q543 275 491 360H640" fill="#123832"/>'+
    repeat(30,j=>`<circle cx="${j*47%154}" cy="${286+j*31%80}" r="${2+j%3}" fill="#f4b455"/>`);
  let scene;
  if(kind===0||kind===5){
    scene=landscape();
    if(kind===5)scene+='<path fill="#193953" opacity=".38" d="M0 0h640v360H0z"/>';
    scene+=`<text x="43" y="144" fill="#fffbe7" font-family="Georgia,serif" font-size="78" font-weight="bold" font-style="italic" letter-spacing="-4" stroke="#473123" paint-order="stroke" stroke-opacity=".8" stroke-width="5">${({0:'Hà Giang',5:'Đà Lạt',8:'Hà Giang',13:'Đà Lạt',16:'Tây Bắc',21:'Đồi thông',24:'Việt Nam',29:'Săn mây'})[i]}</text>`;
  }else if(kind===1){
    scene=repeat(15,j=>`<path d="M0 ${j*33-80}l640 80" stroke="#602a18" opacity=".18" stroke-width="3"/>`)+
      '<g transform="rotate(-12 325 180)"><rect x="303" y="13" width="308" height="330" rx="14" fill="#e3c293"/><circle cx="427" cy="177" r="152" fill="#171c1c"/>'+
      repeat(19,j=>`<circle cx="427" cy="177" r="${51+j*5.1}" fill="none" stroke="#73655a" stroke-opacity=".55"/>`)+
      '<circle cx="427" cy="177" r="48" fill="#e36039"/><circle cx="427" cy="177" r="6" fill="#f3e8cb"/><path d="M579 50v97l-68 71" fill="none" stroke="#383532" stroke-width="11"/><rect x="54" y="15" width="307" height="315" fill="#173d42"/><circle cx="212" cy="154" r="109" fill="#ed673a"/><path d="M55 210q134-97 306-14v134H55" fill="#ebba6f"/><path d="M54 274q139 36 307-41v97H54" fill="#b94932"/><text x="86" y="162" fill="#fff6d4" font-size="58" font-weight="bold" font-family="Georgia,serif" font-style="italic">Nhạc Việt</text></g>';
  }else if(kind===2||kind===7){
    scene=sun+birds+ridge(188,85,'#467984',.5)+ridge(235,55,'#215760',3)+
      '<path d="M0 228h640v140H0" fill="#469699"/>'+repeat(60,j=>`<path d="M${j*89%650} ${230+j*23%130}h${j%8*8}" stroke="#b1d3c0" stroke-width="3"/>`)+
      '<path d="M226 248h166l-33 21H256" fill="#63332b"/><path d="M309 55v185h-85z" fill="#fff5dc"/><path d="M318 92v148h78" fill="#df6b40"/><path d="M0 102Q70 209 116 360H0M640 134Q533 257 503 360H640" fill="#153b39"/>';
  }else if(kind===3){
    scene='<g transform="rotate(-9 320 180)"><rect x="112" y="38" width="406" height="249" rx="16" fill="#141c22"/><rect x="125" y="52" width="380" height="220" fill="#ed8555"/><circle cx="325" cy="160" r="93" fill="#ffdc88"/><path d="m125 259 90-130 134 126 89-111 67 78v50H125" fill="#315958"/><path d="M112 287h406l69 43H42" fill="#d0d9d3"/><path d="M278 287h71l19 16H260" fill="#82908e"/></g>';
  }else if(kind===4){
    scene=sun+birds+repeat(18,j=>`<path d="M${j*41-10} 360v-${80+j*97%160}l27 -26 25 26v260" fill="${['#ae4432','#366168','#db783b'][j%3]}"/>`)+repeat(40,j=>`<rect x="${j%16*41}" y="${230+Math.floor(j/16)*45}" width="16" height="26" fill="#ffdf97"/>`)+
      '<path d="M0 315h640v45H0" fill="#29434a"/><path d="M0 12Q270 168 640 37" fill="none" stroke="#3f3727" stroke-width="4"/>'+repeat(9,j=>`<ellipse cx="${44+j*70}" cy="${56+66*Math.sin((j+.15)/3)}" rx="17" ry="23" fill="#ce3725" stroke="#f9b139" stroke-width="4"/>`);
  }else{
    scene='<circle cx="319" cy="187" r="170" fill="#7b452b"/><circle cx="319" cy="177" r="163" fill="#fff3d8"/><circle cx="319" cy="177" r="133" fill="#be542c"/>'+
      repeat(32,j=>`<ellipse cx="${319+Math.sin(j*12)*75}" cy="${177+Math.cos(j*7)*74}" rx="42" ry="21" fill="${['#ffde9b','#508243','#ed9556','#f9f0be'][j%4]}" transform="rotate(${j*73} 319 177)"/>`)+
      '<path d="m444 247 195-180m-189 199L648 92" stroke="#462a1f" stroke-width="12"/>';
  }
  return `<svg class="art" viewBox="0 0 640 360" preserveAspectRatio="xMidYMid slice" aria-hidden="true"><defs><linearGradient id="${id}" x2="0" y2="1"><stop stop-color="${colors[0]}"/><stop offset="1" stop-color="${colors[1]}"/></linearGradient><pattern id="p${id}" width="31" height="29" patternUnits="userSpaceOnUse">${repeat(22,j=>`<circle cx="${j*13%31}" cy="${j*j*3%29}" r=".95" fill="${j%2?'#210d08':'#fff'}" opacity=".13"/>`)}</pattern></defs><path fill="url(#${id})" d="M0 0h640v360H0z"/>${scene}<path fill="url(#p${id})" d="M0 0h640v360H0z"/></svg>`;
}
