/* Live playback stays in the browser; one latest-frame request at a time. */
(() => {
  const video = $('live-video'), canvas = $('live-overlay');
  const capture = document.createElement('canvas');
  const roiOptions = {full:[0,0,1,1],center:[.25,.15,.75,.95],left:[0,0,.5,1],right:[.5,0,1,1]};
  const liveState = {active:false,starting:false,generation:0,id:null,stream:null,url:null,file:null,
    seq:0,eventAck:"",cleanup:Promise.resolve(),timer:null,abort:null,last:null,lastAt:0,times:[],events:[],describing:false,descriptionItem:null,lastDescription:0,pendingDescriptions:[]};
  async function request(url,options={}) {
    const response = await fetch(url,options);
    const data = await response.json();
    if (!response.ok) { const e = new Error(typeof data.detail==='string'?data.detail:'입력값을 확인해 주세요.'); e.status=response.status; throw e; }
    return data;
  }
  function config() { return {source:$('live-source').value,location:$('live-location').value,roi:roiOptions[$('live-roi').value],dwell_seconds:Number($('live-dwell').value),min_people:1,detect_falls:$('live-falls').checked,detect_presence:$('live-presence').checked,presence_seconds:Number($('live-presence-seconds').value)}; }
  function controls() {
    const locked = liveState.active || liveState.starting;
    ['live-source','live-select-file','live-file','live-example-fall','live-example-normal','live-location','live-roi','live-dwell','live-falls','live-presence','live-presence-seconds'].forEach(id=>$(id).disabled=locked);
    $('live-start').disabled=locked;
    $('live-stop').disabled=!locked;
    $('live-start').textContent=liveState.starting?'연결 중…':'분석 시작 →';
    $('live-describe').disabled=!liveState.active||!liveState.last||liveState.describing;
    $('live-select-file').hidden=$('live-source').value!=='file';$('live-examples').hidden=$('live-source').value!=='file';
  }
  function clearResults() {
    liveState.last=null; liveState.lastAt=0; liveState.times=[];
    ['live-fps','live-latency','live-people'].forEach(id=>$(id).textContent='—');
    $('live-age').textContent='대기';$('live-tracks').replaceChildren();$('live-pose-status').textContent='자세 감지 대기';$('live-candidate-count').textContent='후보 '+liveState.events.filter(item=>['fall_candidate','long_presence'].includes(item.analysis.event_kind)).length+'건'; $('live-zone-count').textContent='0';
    $('live-rule-badge').textContent='대기'; $('live-rule-badge').className='tag';
    $('live-dwell-bar').style.width='0%'; $('live-rule-text').textContent='새 장면을 기다리고 있습니다.';
    draw();
  }
  function stop(release=true,message='관제를 중지했습니다. 다시 시작하면 감지 시간이 초기화됩니다.') {
    liveState.generation++; liveState.active=false; liveState.starting=false;
    clearTimeout(liveState.timer); liveState.abort?.abort(); liveState.abort=null;
    const id=liveState.id; liveState.id=null;window.dispatchEvent(new CustomEvent('sightline:session',{detail:null}));
    if(id) liveState.cleanup=fetch(`/api/live/sessions/${id}`,{method:'DELETE',keepalive:true}).catch(()=>{});
    video.pause();
    if(release&&liveState.stream) {liveState.stream.getTracks().forEach(t=>t.stop());liveState.stream=null;video.srcObject=null;$('live-empty').hidden=false;}
    $('live-badge').textContent='중지'; $('live-badge').className='tag';
    $('live-status').textContent=message; $('live-input-state').textContent='분석 중지';
    clearResults(); controls();
  }
  async function start() {
    if(liveState.active||liveState.starting)return;
    if($('live-source').value==='file'&&!liveState.file)return toast('재생할 영상 파일을 먼저 선택해 주세요.',true);
    const token=++liveState.generation;
    liveState.starting=true; controls();
    $('live-status').textContent='영상 입력을 연결하고 있습니다.';
    try {
      await liveState.cleanup;
      if(token!==liveState.generation)return;
      if($('live-source').value==='camera') {
        if(!navigator.mediaDevices?.getUserMedia)throw new Error('이 브라우저에서는 카메라를 연결할 수 없습니다. localhost 주소의 Edge 또는 Chrome을 사용해 주세요.');
        const stream=await navigator.mediaDevices.getUserMedia({video:{width:{ideal:1280},height:{ideal:720}},audio:false});
        if(token!==liveState.generation){stream.getTracks().forEach(t=>t.stop());return;}
        liveState.stream=stream; video.srcObject=stream; video.controls=false;
        stream.getVideoTracks().forEach(track=>track.addEventListener('ended',()=>{if(liveState.active||liveState.starting)stop(true,'카메라 연결이 끊겼습니다. 연결 후 다시 시작해 주세요.');}));
      } else {video.controls=true;if(video.ended)video.currentTime=0;video.playbackRate=1;}
      const session=await request('/api/live/sessions',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(config())});
      if(token!==liveState.generation){await fetch(`/api/live/sessions/${session.id}`,{method:'DELETE'});return;}
      liveState.id=session.id;
      await video.play();
      if(token!==liveState.generation)return;
      if(video.paused||video.ended)throw new Error('영상 재생이 중지되었습니다. 분석 시작을 다시 눌러 주세요.');
      liveState.active=true;liveState.starting=false;liveState.seq=0;liveState.eventAck="";liveState.events=[];liveState.lastDescription=0;
      clearResults();renderEvents();
      $('live-empty').hidden=true;$('live-source-label').hidden=false;
      $('live-source-label').textContent=`${config().location} · ${config().source==='camera'?'PC 카메라':'파일 재생'}`;
      $('live-badge').textContent=config().source==='camera'?'● LIVE':'▶ 재생 분석';$('live-badge').className='tag live-on';
      $('live-input-state').textContent='연결됨';$('live-status').textContent='사람·물체를 분석하고 있습니다. 지정 구역의 사람 감지를 확인하세요.';
      window.dispatchEvent(new CustomEvent('sightline:session',{detail:liveState.id}));
      controls();loop(token);
    } catch(error) {
      if(token!==liveState.generation)return;
      const message=error.name==='NotAllowedError'?'카메라 사용 권한이 필요합니다. 브라우저의 카메라 권한을 허용한 뒤 다시 시작해 주세요.':error.name==='NotFoundError'?'연결된 카메라가 없습니다. USB 웹캠을 연결하거나 동영상 재생을 선택해 주세요.':error.name==='NotReadableError'?'카메라를 열 수 없습니다. 다른 앱의 카메라 사용을 종료한 뒤 다시 시도해 주세요.':error.message;
      stop(true,message);toast(message,true);
    }
  }
  let failures=0,lastSourceTime=-1;
  async function loop(token) {
    if(!liveState.active||token!==liveState.generation)return;
    const started=performance.now();
    try {
      if(video.paused||video.ended||video.readyState<2||!video.videoWidth)return;
      const sourceTime=video.currentTime;
      if(sourceTime===lastSourceTime)return;
      lastSourceTime=sourceTime;
      const scale=Math.min(1,640/Math.max(video.videoWidth,video.videoHeight));
      capture.width=Math.round(video.videoWidth*scale);capture.height=Math.round(video.videoHeight*scale);
      capture.getContext('2d').drawImage(video,0,0,capture.width,capture.height);
      const blob=await new Promise(resolve=>capture.toBlob(resolve,'image/jpeg',.82));
      if(!blob)throw new Error('영상 장면을 읽지 못했습니다.');
      if(!liveState.active||token!==liveState.generation)return;
      const form=new FormData();form.append('file',blob,'frame.jpg');form.append('seq',String(++liveState.seq));form.append('source_time',String(sourceTime));form.append('event_ack',liveState.eventAck);
      const controller=new AbortController();liveState.abort=controller;
      const timeout=setTimeout(()=>controller.abort(),4000);
      let data;
      try {data=await request(`/api/live/sessions/${liveState.id}/frames`,{method:'POST',body:form,signal:controller.signal});}
      finally {clearTimeout(timeout);if(liveState.abort===controller)liveState.abort=null;}
      if(!liveState.active||token!==liveState.generation)return;
      if(failures)$('live-status').textContent='연결을 복구했습니다. 최신 장면을 분석하고 있습니다.';
      failures=0;liveState.last=data;liveState.lastAt=started;
      const received=performance.now();liveState.times.push(received);liveState.times=liveState.times.filter(t=>t>received-5000);
      const times=liveState.times;
      $('live-fps').textContent=times.length>=5&&times.at(-1)-times[0]>=800?`${((times.length-1)*1000/(times.at(-1)-times[0])).toFixed(1)} FPS`:'측정 중';
      $('live-latency').textContent=`${Math.round(received-started)} ms`;
      $('live-people').textContent=`${data.detections.filter(d=>d.class_id===0).length}명`;
      $('live-zone-count').textContent=data.rule.people_in_zone;
      const rule=data.rule;
      $('live-rule-badge').textContent=({recorded:'기록됨',observing:'감지 중',clear:'사람 없음'})[rule.state];
      $('live-rule-badge').className=rule.latched?'tag amber-tag':rule.state==='observing'?'tag blue':'tag';
      $('live-dwell-bar').style.width=`${Math.min(100,rule.elapsed/config().dwell_seconds*100)}%`;
      $('live-rule-text').textContent=rule.latched?'이 감지 구간의 장면을 기록했습니다.':rule.state==='observing'?`${rule.elapsed.toFixed(1)}초 / ${config().dwell_seconds}초 연속 감지 중`:'지정 구역에서 사람이 탐지되지 않았습니다.';
      const receivedEvents=data.events||[];
      const newEvents=receivedEvents.filter(item=>!liveState.events.some(existing=>existing.id===item.id));
      if(receivedEvents.length)liveState.eventAck=receivedEvents.at(-1).id;
      if(newEvents.length){
        for(const item of newEvents)liveState.events.unshift(item);
        renderEvents();refreshRecords().catch(()=>{});
        window.dispatchEvent(new CustomEvent('sightline:events',{detail:newEvents}));
        if($('live-auto-describe').checked){for(const item of newEvents)liveState.pendingDescriptions.push(item);liveState.pendingDescriptions=liveState.pendingDescriptions.slice(-10);}
      }
      renderPoses(data);controls();draw();
    } catch(error) {
      if(!liveState.active||token!==liveState.generation)return;
      if(error.status===410){stop(true,error.message);return;}
      if(error.status===429)return;
      failures++;
      $('live-status').textContent=error.name==='AbortError'?'분석 응답이 늦어 최신 장면으로 다시 연결합니다.':error.message;
      if(failures>=3){stop(true,'영상 분석 연결이 끊겼습니다. 서버 상태를 확인한 뒤 다시 시작해 주세요.');return;}
    } finally {
      if(liveState.active&&token===liveState.generation)liveState.timer=setTimeout(()=>loop(token),Math.max(0,200-(performance.now()-started)));
    }
  }
  function draw() {
    const stage=$('live-stage'),w=stage.clientWidth,h=stage.clientHeight,dpr=window.devicePixelRatio||1;
    canvas.width=Math.round(w*dpr);canvas.height=Math.round(h*dpr);
    const ctx=canvas.getContext('2d');ctx.scale(dpr,dpr);ctx.clearRect(0,0,w,h);
    if(!video.videoWidth||!$('live-empty').hidden)return;
    const scale=Math.min(w/video.videoWidth,h/video.videoHeight),vw=video.videoWidth*scale,vh=video.videoHeight*scale,left=(w-vw)/2,top=(h-vh)/2;
    const [x1,y1,x2,y2]=roiOptions[$('live-roi').value];
    ctx.strokeStyle='#54a7ff';ctx.fillStyle='#54a7ff0d';ctx.lineWidth=1.5;ctx.setLineDash([6,5]);
    ctx.fillRect(left+x1*vw,top+y1*vh,(x2-x1)*vw,(y2-y1)*vh);ctx.strokeRect(left+x1*vw+1,top+y1*vh+1,(x2-x1)*vw-2,(y2-y1)*vh-2);ctx.setLineDash([]);
    if(!liveState.active||!liveState.last||performance.now()-liveState.lastAt>1500)return;
    const edges=[[11,12],[11,13],[13,15],[12,14],[14,16],[11,23],[12,24],[23,24],[23,25],[25,27],[24,26],[26,28]];
    for(const pose of liveState.last.poses||[]){
      const joints=pose.landmarks;ctx.strokeStyle=pose.posture==='fall_candidate'?'#ff8c8c':'#ffe69d';ctx.fillStyle=ctx.strokeStyle;ctx.lineWidth=2;
      for(const [a,b] of edges){if(joints[a][2]<.5||joints[b][2]<.5)continue;ctx.beginPath();ctx.moveTo(left+joints[a][0]*vw,top+joints[a][1]*vh);ctx.lineTo(left+joints[b][0]*vw,top+joints[b][1]*vh);ctx.stroke();}
      ctx.font='600 12px system-ui';ctx.fillText(pose.track_id+(pose.posture==='fall_candidate'?' · 낙상 후보':''),Math.max(4,left+pose.box[0]*vw),Math.max(16,top+pose.box[1]*vh-5));
    }
    for(const d of liveState.last.detections){
      const [a,b,c,e]=d.box,x=left+a*vw,y=top+b*vh,bw=(c-a)*vw,bh=(e-b)*vh,color=d.class_id===0?'#71f1be':'#73bcff';
      ctx.strokeStyle=color;ctx.lineWidth=2;ctx.strokeRect(x,y,bw,bh);
      const label=`${d.label} ${Math.round(d.score*100)}%`;ctx.font='600 12px system-ui';const tw=ctx.measureText(label).width+12;
      const tx=Math.min(x,w-tw),ty=Math.max(0,y-23);ctx.fillStyle=color;ctx.fillRect(tx,ty,tw,22);ctx.fillStyle='#102632';ctx.fillText(label,tx+6,ty+15);
      if(d.in_zone){ctx.fillStyle='#71f1be';ctx.beginPath();ctx.arc(x+bw/2,y+bh,4,0,Math.PI*2);ctx.fill();}
    }
  }
  function renderPoses(data){
    $('live-pose-status').textContent=data.pose_error?'자세 분석 연결 확인 필요':data.pose_limited?'최대 3대상 자세 분석 중':config().detect_falls||config().detect_presence?`자세 ${data.poses?.length||0}대상 분석`:'자세 분석 꺼짐';
    const candidates=liveState.events.filter(item=>['fall_candidate','long_presence'].includes(item.analysis.event_kind));
    $('live-candidate-count').textContent=`후보 ${candidates.length}건`;
    const labels={standing:'상체 수직',horizontal:'상체 수평',changing:'자세 변화',uncertain:'연결 불확실',fall_checking:'자세 변화 확인 중',fall_candidate:'낙상 후보'};
    $('live-tracks').innerHTML=(data.poses||[]).map(p=>`<div class="pose-track ${p.posture==='fall_candidate'?'candidate':''}"><span>${escapeHtml(p.track_id)}</span><strong>${labels[p.posture]||'확인 중'}</strong><small>구역 ${p.zone_seconds}초</small></div>`).join('');
  }
  function renderEvents(){
    $('live-event-count').textContent=liveState.events.length;
    const labels={zone_occupancy:'구역 내 사람 감지',fall_candidate:'낙상 후보',long_presence:'장기 체류 후보'};
    $('live-events').innerHTML=liveState.events.length?liveState.events.map(item=>`<button class="live-event" data-live-event="${item.id}"><img src="${mediaUrl(item,item.analysis.source)}" alt="감지 시점"><div><span class="tag ${item.analysis.event_kind==='fall_candidate'?'red-tag':'amber-tag'}">${labels[item.analysis.event_kind]||'구역 내 사람 감지'}</span><h3>${escapeHtml(item.location)}</h3><p>${stamp(item.created_at)} · ${item.analysis.frame_count}개 장면</p><small>${item.analysis.live.config.source==='file'?`영상 ${seconds(item.analysis.live.source_time)}`:'PC 카메라'} · 검토 전</small></div><span>↗</span></button>`).join(''):'<p class="live-event-empty">구역 감지·낙상 후보·장기 체류 후보를 장면과 함께 남깁니다.</p>';
    $('live-events').querySelectorAll('[data-live-event]').forEach(button=>button.addEventListener('click',()=>openLiveRecord(button.dataset.liveEvent)));
  }
  async function openLiveRecord(id){
    if(state.busy)return toast('진행 중인 작업이 끝난 뒤 기록을 열어 주세요.');
    try{const item=await api(`/api/analyses/${id}`);if(!state.busy)renderRecord(item);}
    catch(e){toast(e.message,true);}
  }
  async function describe(eventId=null,automaticItem=null){
    if((!liveState.active&&!automaticItem)||liveState.describing)return;
    const sessionId=automaticItem?.analysis.live.session_id||liveState.id;liveState.describing=true;controls();
    $('live-description-progress').hidden=false;$('live-description-status').textContent='장면 설명을 요청하고 있습니다.';
    try{
      const task=await request(`/api/live/sessions/${sessionId}/describe`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({event_id:eventId})});
      liveState.lastDescription=Date.now();
      $('live-description-status').textContent=`${stamp(task.captured_at)} 장면 설명 중`;
      for(let attempt=0;attempt<400;attempt++){
        await new Promise(resolve=>setTimeout(resolve,1500));
        const job=await request(`/api/jobs/${task.job_id}`);
        if(job.status==='failed')throw new Error(job.error||'장면 설명에 실패했습니다.');
        if(job.status==='completed'){
          const item=job.result;liveState.descriptionItem=item;
          const description=item.analysis.description||item.analysis;
          $('live-description-image').src=mediaUrl(item,item.analysis.source);
          $('live-description-time').textContent=`${stamp(item.analysis.live.captured_at)} 캡처 · ${description.seconds}초 소요${sessionId!==liveState.id?' · 이전 관제 장면':''}`;
          $('live-description-text').textContent=description.text;
          $('live-description-origin').textContent=isKoreanTranslation(description)?'AI 설명 · 한국어 번역':'SmolVLM2';
          showOriginal('live-description-original',description.text_original);
          $('live-description-result').hidden=false;$('live-description-empty').hidden=true;
          await refreshRecords();return;
        }
      }
      throw new Error('설명 처리가 오래 걸리고 있습니다. 완료 여부는 분석 기록에서 확인해 주세요.');
    }catch(e){if(automaticItem&&e.status===409)liveState.pendingDescriptions.unshift(automaticItem);$('live-description-empty').hidden=false;$('live-description-empty').textContent=e.message;}
    finally{liveState.describing=false;$('live-description-progress').hidden=true;controls();refreshHealth();}
  }
  $('live-start').addEventListener('click',()=>{failures=0;lastSourceTime=-1;start();});
  $('live-stop').addEventListener('click',()=>stop());
  $('live-select-file').addEventListener('click',()=>$('live-file').click());
  $('live-source').addEventListener('change',()=>{stop();video.removeAttribute('src');video.load();$('live-empty').hidden=false;$('live-source-label').hidden=true;$('live-filename').textContent='';liveState.file=null;if(liveState.url){URL.revokeObjectURL(liveState.url);liveState.url=null;}$('live-file').value='';$('live-status').textContent=$('live-source').value==='file'?'영상 파일을 선택한 뒤 분석 시작을 눌러 주세요.':'분석 시작을 누르면 카메라 권한을 요청합니다.';controls();});
  async function selectExample(kind){
    if(liveState.active||liveState.starting)return;
    const token=++liveState.generation;
    $('live-example-fall').disabled=true;$('live-example-normal').disabled=true;
    try{
      const response=await fetch(`/api/samples/${kind}`);if(!response.ok)throw new Error('예제 영상을 열 수 없습니다. 파일을 직접 선택해 주세요.');
      const blob=await response.blob();
      if(token!==liveState.generation||liveState.active||liveState.starting||$('live-source').value!=='file')return;
      if(liveState.url)URL.revokeObjectURL(liveState.url);
      liveState.file=new File([blob],kind==='fall'?'공개 연기 낙상 예제.mp4':'공개 일상동작 예제.mp4',{type:'video/mp4'});
      liveState.url=URL.createObjectURL(liveState.file);video.srcObject=null;video.src=liveState.url;video.controls=true;video.load();
      $('live-filename').textContent=liveState.file.name;$('live-location').value=kind==='fall'?'연기 낙상 예제':'일상동작 예제';
      $('live-status').textContent='실제 사고가 아닌 공개 연기 영상입니다. 분석 시작을 눌러 확인하세요.';
    }catch(e){toast(e.message,true);}finally{controls();}
  }
  $('live-example-fall').addEventListener('click',()=>selectExample('fall'));
  $('live-example-normal').addEventListener('click',()=>selectExample('normal'));
  $('live-file').addEventListener('change',event=>{const file=event.target.files[0];if(!file)return;liveState.generation++;if(liveState.url)URL.revokeObjectURL(liveState.url);liveState.file=file;liveState.url=URL.createObjectURL(file);video.srcObject=null;video.src=liveState.url;video.controls=true;video.load();$('live-filename').textContent=file.name;$('live-status').textContent='준비되었습니다. 분석 시작을 누르면 영상 재생과 탐지를 함께 시작합니다.';});
  video.addEventListener('loadedmetadata',()=>{$('live-empty').hidden=true;draw();});
  video.addEventListener('pause',()=>{if(liveState.active&&$('live-source').value==='file'&&!video.ended)stop(false,'영상이 일시정지되었습니다. 분석 시작을 누르면 현재 위치부터 감지합니다.');});
  video.addEventListener('seeking',()=>{if(liveState.active)stop(false,'재생 위치를 변경했습니다. 분석 시작을 눌러 이 위치부터 감지해 주세요.');});
  video.addEventListener('ratechange',()=>{if(video.playbackRate!==1){if(liveState.active)stop(false,'감지 시간은 1배속을 기준으로 합니다. 분석 시작을 누르면 1배속으로 재생합니다.');}});
  video.addEventListener('ended',()=>{if(liveState.active)stop(false,liveState.events.length?'영상 재생이 끝났습니다. 감지 장면은 분석 기록에 저장되어 있습니다.':'영상 재생이 끝났습니다. 이번 관제에서 기록된 감지 장면은 없습니다.');});
  video.addEventListener('error',()=>{if(video.getAttribute('src')){stop(true,'이 영상을 재생할 수 없습니다. H.264 MP4 또는 WebM 파일을 사용해 주세요.');toast('브라우저에서 지원하는 영상 형식으로 다시 선택해 주세요.',true);}});
  $('live-roi').addEventListener('change',draw);
  $('live-describe').addEventListener('click',()=>describe());
  $('live-description-open').addEventListener('click',()=>{if(liveState.descriptionItem)openLiveRecord(liveState.descriptionItem.id);});
  window.addEventListener('sightline:view',event=>{if(event.detail!=='live'&&(liveState.active||liveState.starting))stop(true,'다른 화면으로 이동해 관제를 중지했습니다. 분석 시작을 누르면 다시 연결합니다.');});
  window.addEventListener('pagehide',()=>{stop();if(liveState.url)URL.revokeObjectURL(liveState.url);});
  document.addEventListener('visibilitychange',()=>{if(document.hidden&&(liveState.active||liveState.starting))stop(true,'화면이 백그라운드로 전환되어 관제를 중지했습니다. 다시 시작해 주세요.');});
  new ResizeObserver(draw).observe($('live-stage'));
  setInterval(()=>{if(liveState.active&&liveState.lastAt){const age=(performance.now()-liveState.lastAt)/1000;$('live-age').textContent=`${age.toFixed(1)}초 전`;if(age>1.5){draw();$('live-tracks').replaceChildren();$('live-pose-status').textContent='새 자세 대기';$('live-rule-badge').textContent='새 장면 대기';$('live-fps').textContent='—';$('live-people').textContent='—';$('live-zone-count').textContent='—';$('live-rule-text').textContent='분석이 지연되고 있습니다. 새 장면에서 감지 시간을 다시 확인합니다.';}}},500);
  setInterval(()=>{
    if(document.hidden||$('view-live').hidden||liveState.describing||!$('live-auto-describe').checked||!liveState.pendingDescriptions.length)return;
    const priority={fall_candidate:0,long_presence:1,zone_occupancy:2};
    liveState.pendingDescriptions.sort((a,b)=>(priority[a.analysis.event_kind]??2)-(priority[b.analysis.event_kind]??2));
    const item=liveState.pendingDescriptions[0];
    if(item.analysis.event_kind==='zone_occupancy'&&Date.now()-liveState.lastDescription<30000)return;
    liveState.pendingDescriptions.shift();describe(item.id,item);
  },1500);
  window.sightlineLive={sessionId:()=>liveState.id};
  controls();
})();

