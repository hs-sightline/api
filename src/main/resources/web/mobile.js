/* Presentation uses the same local records and model APIs. */
(() => {
  const icon=name=>`<svg class="icon" aria-hidden="true"><use href="/static/assets/icons.svg#${name}"></use></svg>`;
  const labels={fall_candidate:'낙상 후보',long_presence:'장기 체류 후보',zone_occupancy:'구역 내 사람 감지'};
  const isCandidate=item=>['fall_candidate','long_presence'].includes(item.analysis.event_kind);
  const sheet=$('voice-sheet');let lastOpener=null,serverAvailable=true;
  function openHistory(status='all',kind='all'){$('history-search').value='';$('history-filter').value=status;state.historyKind=kind;showView('history');}
  function renderHome(){
    const items=state.items,pending=items.filter(item=>item.status==='unreviewed'),candidates=items.filter(item=>isCandidate(item)&&item.status!=='resolved');
    $('home-pending').textContent=pending.length;$('home-resolved').textContent=items.filter(item=>item.status==='resolved').length;
    $('nav-count').textContent=pending.length>99?'99+':pending.length;$('nav-count').hidden=!pending.length;$('header-alert-dot').hidden=!pending.length;
    $('home-attention').classList.toggle('has-candidates',!!candidates.length);
    $('home-attention-title').textContent=candidates.length?`확인할 위험 후보가 ${candidates.length}건 있어요`:pending.length?`검토를 기다리는 기록 ${pending.length}건`:'확인할 위험 후보가 없어요';
    $('home-attention-note').textContent=candidates.length?'저장된 장면을 보고 상태를 확인해 주세요':pending.length?'장면을 확인하고 조치 내용을 남겨보세요':'관제 중 감지된 후보가 여기에 표시됩니다';
    $('home-attention').onclick=()=>openHistory(candidates.length?'pending':pending.length?'unreviewed':'all',candidates.length?'candidate':'all');
    if(!serverAvailable){$('home-attention-title').textContent='분석 서버 연결을 확인해 주세요';$('home-attention-note').textContent='PC에서 Sightline을 실행하면 다시 연결됩니다';}const recent=items[0];if(recent){const image=$('home-scene');image.src=mediaUrl(recent,recent.analysis.live?recent.analysis.source:recent.analysis.frames[0].name);image.hidden=false;$('home-scene-empty').hidden=true;$('home-scene-location').textContent=recent.location;$('home-scene-time').textContent=`${stamp(recent.created_at)} · ${labels[recent.analysis.event_kind]||'장면 분석'}`;}else{$('home-scene').hidden=true;$('home-scene-empty').hidden=false;}
    $('home-events').innerHTML=items.length?items.slice(0,3).map(item=>`<button class="event-row" data-home-record="${item.id}"><img src="${mediaUrl(item,item.analysis.live?item.analysis.source:item.analysis.frames[0].name)}" alt="저장된 장면"><div><strong class="event-name"><i class="event-indicator ${isCandidate(item)?'danger':''}"></i>${labels[item.analysis.event_kind]||'장면 분석'}</strong><p>${escapeHtml(item.location)}</p><small>${stamp(item.created_at)} · ${statusLabels[item.status]}</small></div>${icon('chevron-right')}</button>`).join(''):'<p class="empty-history">첫 번째 기록을 기다리고 있어요.<br>관제를 시작해 현장을 살펴보세요.</p>';
    $('home-events').querySelectorAll('[data-home-record]').forEach(button=>button.addEventListener('click',()=>{if(state.busy)return toast('진행 중인 작업이 끝난 뒤 기록을 열어 주세요.');const item=state.items.find(item=>item.id===button.dataset.homeRecord);if(item)renderRecord(item);}));
  }
  function closeVoice(){if(sheet.open)sheet.close();}
  document.querySelectorAll('[data-voice-open]').forEach(button=>button.addEventListener('click',()=>{if(sheet.open)return;lastOpener=button;sheet.showModal();$('voice-close').focus({preventScroll:true});}));
  $('voice-close').addEventListener('click',closeVoice);
  sheet.addEventListener('click',event=>{if(event.target===sheet){const box=sheet.getBoundingClientRect();if(event.clientX<box.left||event.clientX>box.right||event.clientY<box.top||event.clientY>box.bottom)closeVoice();}});
  sheet.addEventListener('close',()=>{$('voice-cancel').click();lastOpener?.focus({preventScroll:true});});
  window.addEventListener('sightline:view',()=>{closeVoice();if(state.view==='home')renderHome();});
  window.addEventListener('sightline:records',renderHome);
  window.addEventListener('sightline:health',event=>{serverAvailable=!!event.detail;renderHome();$('settings-server').textContent=event.detail?'연결됨':'연결 확인';$('settings-server').className=event.detail?'tag resolved':'tag attention';$('home-monitor-state').textContent=event.detail?'관제 대기':'서버 연결 확인';if(!event.detail){$('home-attention-title').textContent='분석 서버 연결을 확인해 주세요';$('home-attention-note').textContent='PC에서 Sightline을 실행하면 다시 연결됩니다';}});
  $('home-date').textContent=new Date().toLocaleDateString('ko-KR',{month:'long',day:'numeric',weekday:'short'});
  $('home-pending-open').addEventListener('click',()=>openHistory('unreviewed'));$('home-resolved-open').addEventListener('click',()=>openHistory('resolved'));$('header-alerts').addEventListener('click',()=>openHistory('unreviewed'));
  $('home-analyze').addEventListener('click',()=>$('new-analysis').click());
  document.querySelectorAll('[data-kind]').forEach(button=>button.addEventListener('click',()=>{state.historyKind=button.dataset.kind;renderHistory();}));
  renderHome();
})();
