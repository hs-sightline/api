/* Push-to-talk uses local Whisper; local Windows speech produces the answer WAV. */
(() => {
  const voice={busy:false,starting:false,recording:false,stream:null,recorder:null,chunks:[],token:0,timer:null,limit:null,abort:null,url:null,lastAnswer:'',lastAlert:0,pendingAlerts:[],session:null};
  const player=$('voice-audio');
  const headers={'Content-Type':'application/json'};
  function controls(){
    const locked=voice.busy||voice.starting||voice.recording;
    $('voice-record').disabled=voice.busy;
    $('voice-record').classList.toggle('recording',voice.recording);
    $('voice-record-label').textContent=voice.starting?'연결 취소':voice.recording?'말하기 완료':'말하기';
    $('voice-cancel').hidden=!locked;
    ['voice-send','voice-text'].forEach(id=>$(id).disabled=locked);
    document.querySelectorAll('[data-voice-query]').forEach(el=>el.disabled=locked);
    $('voice-replay').disabled=locked;
  }
  function release(){
    clearInterval(voice.timer);clearTimeout(voice.limit);
    if(voice.stream)voice.stream.getTracks().forEach(track=>track.stop());voice.stream=null;
    voice.recording=false;voice.starting=false;
  }
  function cancel(){
    voice.token++;voice.abort?.abort();voice.abort=null;
    if(voice.recorder&&voice.recorder.state!=='inactive')voice.recorder.stop();voice.recorder=null;
    release();voice.busy=false;voice.chunks=[];voice.pendingAlerts=[];player.pause();
    $('voice-status').textContent='버튼을 누르고 말씀해 주세요.';$('voice-timer').textContent='한 번에 최대 20초';controls();
  }
  async function request(url,options={}){
    const response=await fetch(url,options);
    if(!response.ok){let data;try{data=await response.json();}catch{}throw new Error(typeof data?.detail==='string'?data.detail:'음성 요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.');}
    return response;
  }
  function renderAnswer(data){
    player.pause();player.hidden=true;player.removeAttribute('src');if(voice.url){URL.revokeObjectURL(voice.url);voice.url=null;}
    voice.lastAnswer=data.answer;$('voice-answer').textContent=data.answer;
    $('voice-answer-basis').textContent=data.captured_at?`영상 ${stamp(data.captured_at)} 시점 · 탐지 결과`:data.intent==='help'?'관제 조회 안내':data.intent==='alert'?'사건 후보 음성 알림':'실제 저장 기록 조회';
    $('voice-answer-wrap').hidden=false;
    $('voice-records').innerHTML=(data.records||[]).map(item=>`<button class="voice-record-link" data-voice-record="${item.id}"><img src="/api/media/${item.id}/${encodeURIComponent(item.thumbnail)}" alt="관련 기록"><span><strong>${escapeHtml(item.label)}</strong><small>${escapeHtml(item.location)} · ${stamp(item.created_at)}</small></span><span>↗</span></button>`).join('');
    $('voice-records').querySelectorAll('[data-voice-record]').forEach(button=>button.addEventListener('click',async()=>{
      if(state.busy)return toast('진행 중인 작업이 끝난 뒤 기록을 열어 주세요.');
      try{const item=await api(`/api/analyses/${button.dataset.voiceRecord}`);if(!state.busy)renderRecord(item);}catch(e){toast(e.message,true);}
    }));
  }
  async function speak(text,token,signal,mode='reply'){
    player.pause();
    const response=await request('/api/speech/synthesize',{method:'POST',headers,body:JSON.stringify({text}),signal});
    const blob=await response.blob();if(token!==voice.token)return;
    if((mode==='reply'&&!$('voice-read').checked)||(mode==='alert'&&!$('voice-alerts').checked))return;
    if(mode==='alert')renderAnswer({answer:text,records:[],intent:'alert'});
    if(voice.url)URL.revokeObjectURL(voice.url);voice.url=URL.createObjectURL(blob);player.src=voice.url;player.hidden=false;
    try{await player.play();$('voice-status').textContent='답변을 읽고 있습니다. 새 질문을 하려면 말하기를 누르세요.';}
    catch{$('voice-status').textContent='음성이 준비되었습니다. 아래 재생 버튼을 눌러 주세요.';}
  }
  async function query(question,token,signal,session){
    $('voice-status').textContent='실제 관제 상태와 기록을 확인하고 있습니다.';
    const response=await request('/api/assistant/query',{method:'POST',headers,body:JSON.stringify({question,session_id:session}),signal});
    const data=await response.json();if(token!==voice.token)return;
    renderAnswer(data);$('voice-status').textContent='답변을 확인해 주세요.';
    if($('voice-read').checked){
      $('voice-status').textContent='한국어 음성을 준비하고 있습니다.';
      try{await speak(data.answer,token,signal);}catch(e){if(e.name==='AbortError')throw e;$('voice-status').textContent=e.message;}
    }
  }
  async function ask(question){
    if(voice.busy||voice.recording||voice.starting||!question.trim())return;
    const token=++voice.token;const session=window.sightlineLive?.sessionId()||null;voice.busy=true;player.pause();controls();
    const controller=new AbortController();voice.abort=controller;const timeout=setTimeout(()=>controller.abort(),90000);
    try{$('voice-text').value=question;await query(question,token,controller.signal,session);}
    catch(e){if(token===voice.token)$('voice-status').textContent=e.name==='AbortError'?'응답이 지연되었습니다. 다시 시도해 주세요.':e.message;}
    finally{clearTimeout(timeout);if(token===voice.token){voice.busy=false;voice.abort=null;controls();}}
  }
  async function submitAudio(blob,token,session){
    if(token!==voice.token)return;
    voice.busy=true;controls();$('voice-status').textContent='이 PC에서 말씀을 인식하고 있습니다.';
    const controller=new AbortController();voice.abort=controller;const timeout=setTimeout(()=>controller.abort(),90000);
    try{
      const form=new FormData();form.append('file',blob,'question.webm');
      const response=await request('/api/speech/transcribe',{method:'POST',body:form,signal:controller.signal});
      const data=await response.json();if(token!==voice.token)return;
      $('voice-text').value=data.text;$('voice-timer').textContent=`녹음 ${data.audio_seconds}초 · 인식 ${data.seconds}초`;
      await query(data.text,token,controller.signal,session);
    }catch(e){if(token===voice.token)$('voice-status').textContent=e.name==='AbortError'?'음성 처리가 지연되었습니다. 다시 시도해 주세요.':e.message;}
    finally{clearTimeout(timeout);if(token===voice.token){voice.busy=false;voice.abort=null;controls();}}
  }
  async function record(){
    if(voice.busy)return;
    if(voice.starting){cancel();return;}
    if(voice.recording){if(voice.recorder?.state==='recording')voice.recorder.stop();release();controls();return;}
    const token=++voice.token;const session=window.sightlineLive?.sessionId()||null;voice.starting=true;player.pause();controls();
    $('voice-status').textContent='마이크를 연결합니다. 브라우저의 권한을 허용해 주세요.';
    try{
      if(!navigator.mediaDevices?.getUserMedia||!window.MediaRecorder)throw new Error('이 브라우저에서 마이크 녹음을 지원하지 않습니다. 아래에 질문을 입력하거나 Edge·Chrome을 사용해 주세요.');
      const stream=await navigator.mediaDevices.getUserMedia({audio:{echoCancellation:true,noiseSuppression:true,autoGainControl:true},video:false});
      if(token!==voice.token){stream.getTracks().forEach(t=>t.stop());return;}
      voice.stream=stream;voice.chunks=[];
      const mime=['audio/webm;codecs=opus','audio/webm','audio/mp4'].find(type=>MediaRecorder.isTypeSupported(type));
      const recorder=new MediaRecorder(stream,mime?{mimeType:mime}:{});voice.recorder=recorder;
      recorder.ondataavailable=event=>{if(token===voice.token&&event.data.size)voice.chunks.push(event.data);};
      recorder.onerror=()=>{if(token===voice.token){cancel();$('voice-status').textContent='마이크 녹음에 실패했습니다. 다시 시도해 주세요.';}};
      recorder.onstop=()=>{
        if(token!==voice.token)return;
        const blob=new Blob(voice.chunks,{type:recorder.mimeType});voice.chunks=[];voice.recorder=null;release();
        if(blob.size)submitAudio(blob,token,session);else{$('voice-status').textContent='녹음된 음성이 없습니다.';controls();}
      };
      recorder.start(250);voice.starting=false;voice.recording=true;controls();
      const started=performance.now();$('voice-status').textContent='듣고 있습니다. 다 말씀하셨으면 말하기 완료를 누르세요.';
      voice.timer=setInterval(()=>$('voice-timer').textContent=`${((performance.now()-started)/1000).toFixed(1)}초 / 20초`,250);
      voice.limit=setTimeout(()=>{if(token===voice.token&&recorder.state==='recording')recorder.stop();release();},19000);
    }catch(e){if(token===voice.token){release();controls();$('voice-status').textContent=e.name==='NotAllowedError'?'마이크 권한이 거부되었습니다. 권한을 허용하거나 질문을 입력해 주세요.':e.name==='NotFoundError'?'연결된 마이크가 없습니다. 마이크를 연결하거나 질문을 입력해 주세요.':e.message;}}
  }
  $('voice-record').addEventListener('click',record);$('voice-cancel').addEventListener('click',cancel);
  $('voice-form').addEventListener('submit',e=>{e.preventDefault();ask($('voice-text').value);});
  document.querySelectorAll('[data-voice-query]').forEach(button=>button.addEventListener('click',()=>ask(button.dataset.voiceQuery)));
  $('voice-read').addEventListener('change',()=>{if(!$('voice-read').checked)player.pause();});
  $('voice-replay').addEventListener('click',async()=>{
    if(!voice.lastAnswer||voice.busy)return;const token=++voice.token;voice.busy=true;controls();
    const controller=new AbortController();voice.abort=controller;
    try{await speak(voice.lastAnswer,token,controller.signal,'manual');}catch(e){if(token===voice.token)$('voice-status').textContent=e.message;}
    finally{if(token===voice.token){voice.busy=false;voice.abort=null;controls();}}
  });
  window.addEventListener('sightline:events',event=>{
    if(!$('voice-alerts').checked)return;
    for(const item of event.detail.filter(item=>['fall_candidate','long_presence'].includes(item.analysis.event_kind))){
      if(!voice.pendingAlerts.some(existing=>existing.id===item.id))voice.pendingAlerts.push(item);
    }
    voice.pendingAlerts=voice.pendingAlerts.slice(-10);
  });
  setInterval(async()=>{
    if(!$('voice-alerts').checked||voice.busy||voice.recording||voice.starting||!voice.pendingAlerts.length||Date.now()-voice.lastAlert<30000)return;
    voice.pendingAlerts.sort((a,b)=>(a.analysis.event_kind==='fall_candidate'?0:1)-(b.analysis.event_kind==='fall_candidate'?0:1));
    const item=voice.pendingAlerts.shift();
    voice.lastAlert=Date.now();const token=++voice.token;voice.busy=true;controls();
    const controller=new AbortController();voice.abort=controller;
    try{await speak(`${item.location}에서 ${item.analysis.event_kind==='fall_candidate'?'낙상 후보':'장기 체류 후보'}가 감지됐습니다. 실제 장면을 확인해 주세요.`,token,controller.signal,'alert');}
    catch(e){if(token===voice.token)$('voice-status').textContent=e.message;}
    finally{if(token===voice.token){voice.busy=false;voice.abort=null;controls();}}
  },750);
  window.addEventListener('sightline:session',event=>{if(event.detail!==voice.session){cancel();voice.session=event.detail;}});
  player.addEventListener('ended',()=>{if(!voice.busy&&!voice.recording)$('voice-status').textContent='새 질문을 하려면 말하기를 누르세요.';});
  window.addEventListener('sightline:view',e=>{if(e.detail!=='live')cancel();});
  window.addEventListener('pagehide',()=>{cancel();if(voice.url)URL.revokeObjectURL(voice.url);});
  document.addEventListener('visibilitychange',()=>{if(document.hidden)cancel();});
  api('/api/speech/status').then(data=>$('voice-engine-state').textContent=data.installed?'로컬 음성 모델 준비됨':'음성 모델 설치 필요').catch(()=>$('voice-engine-state').textContent='서버 연결 확인 필요');
  controls();
})();
