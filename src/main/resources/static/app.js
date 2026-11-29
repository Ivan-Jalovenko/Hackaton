let events = [];
let eventsStatus = 'loading';
let activeEventId = null;
let currentRole = 'user';
let toastTimer;
const $ = id => document.getElementById(id);
function escapeHTML(value=''){return String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function formatDate(value,opts={day:'numeric',month:'short',year:'numeric'}){if(!value)return 'Date to be announced';const d=new Date(value+'T12:00:00');return Number.isNaN(d.getTime())?value:new Intl.DateTimeFormat('en-GB',opts).format(d)}
function initials(name){return name.split(/\s+/).map(x=>x[0]).slice(0,2).join('').toUpperCase()}
function showToast(message){const el=$('toast');el.textContent=message;el.classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>el.classList.remove('show'),2600)}
function setRole(role){currentRole=role;document.body.classList.toggle('is-admin',role==='admin');$('roleSelect').value=role;if($('mobileRoleSelect'))$('mobileRoleSelect').value=role;if(activeEventId)renderDetail();}
// Activities are stored as wall-clock values in UTC, so both helpers read the UTC fields.
function dayOf(iso){
  if(!iso)return '';
  const date=new Date(iso);
  if(Number.isNaN(date.getTime()))return String(iso).slice(0,10);
  return date.toISOString().slice(0,10);
}
function clockOf(iso){
  if(!iso)return '';
  const date=new Date(iso);
  if(Number.isNaN(date.getTime()))return String(iso).slice(11,16);
  return date.toISOString().slice(11,16);
}
// The API returns activities with ISO timestamps; the UI works with a flat event shape.
function mapApiEvent(api){
  const activities=Array.isArray(api.activities)?api.activities:[];
  const first=activities[0]||null;
  return {
    id:String(api.id),
    name:api.name||'Untitled event',
    description:api.description||'',
    owner:Boolean(api.owner),
    joined:Boolean(api.joined),
    venue:first?.location||'To be announced',
    date:dayOf(first?.timeStart),
    time:clockOf(first?.timeStart),
    category:'Event',
    sessions:activities.map(activity=>({
      id:String(activity.id),
      name:activity.name||'Session',
      type:activity.location||'Session',
      date:dayOf(activity.timeStart),
      start:clockOf(activity.timeStart),
      end:clockOf(activity.timeEnd),
      room:activity.location||'TBA'
    })),
    people:(api.people||[]).map(person=>({
      id:String(person.id),
      name:person.name||'Member',
      email:person.email||'',
      role:person.role||'Participant',
      creator:Boolean(person.creator)
    }))
  };
}
async function loadEvents(){
  eventsStatus='loading';
  renderHome();
  const result=await apiRequest('/api/v1/events');
  eventsStatus=result.ok?'ready':'error';
  events=result.ok?((result.data||[]).map(mapApiEvent)):[];
  renderHome();
  if(activeEventId)renderDetail();
}
function renderHome(){
  const grid=$('eventGrid');
  if(eventsStatus==='loading'){grid.innerHTML='<div class="empty-state">Loading events…</div>';return;}
  if(eventsStatus==='error'){grid.innerHTML='<div class="empty-state">Events could not be loaded. Make sure the server and the database are running, then reload the page.</div>';return;}
  const query=$('searchInput').value.trim().toLowerCase();
  const filter=$('dateFilter').value;
  const today=new Date().toISOString().slice(0,10);
  const shown=events.filter(e=>(e.name+' '+e.description+' '+e.venue+' '+(e.category||'')).toLowerCase().includes(query)&&(filter==='all'||!e.date||e.date>=today));
  grid.innerHTML=shown.map((e,i)=>`<article class="event-card">
    <button type="button" class="event-open cover-${(i%4)+1}" data-open="${escapeHTML(e.id)}" aria-label="Open event: ${escapeHTML(e.name)}">
      <span class="cover-label">${escapeHTML(e.category||'EVENT')}</span>
      <span class="cover-symbol" aria-hidden="true">${['✳','◈','✦','◎'][i%4]}</span>
      <span class="cover-date">${escapeHTML(formatDate(e.date,{day:'numeric',month:'long',year:'numeric'}).toUpperCase())}</span>
      <span class="cover-main">
        <span class="cover-title">${escapeHTML(e.name)}</span>
        <span class="cover-facts"><span>◷ ${escapeHTML(e.time||'TBA')}</span><span>⌖ ${escapeHTML(e.venue)}</span></span>
        <span class="cover-open-hint">View event →</span>
      </span>
    </button>
    ${e.owner
      ? `<button type="button" class="delete-link delete-link-floating" data-delete="${escapeHTML(e.id)}" title="Delete this event for everyone">Delete ×</button>`
      : `<button type="button" class="delete-link delete-link-floating" data-leave="${escapeHTML(e.id)}" title="Remove this event from your list">Remove ×</button>`}
  </article>`).join('');
  if(!shown.length)grid.innerHTML=events.length
    ? '<div class="empty-state">No events found. Try another search.</div>'
    : activeProfile()
      ? '<div class="empty-state">Your list is empty. Use “Create event” to host one, or “Add by ID” to add an event somebody shared with you.</div>'
      : '<div class="empty-state">Sign in to see your events.</div>';
}
function openEvent(id){activeEventId=id;renderDetail();$('homeView').classList.add('hidden');$('detailView').classList.remove('hidden');$('authView').classList.add('hidden');window.scrollTo({top:0,behavior:'smooth'})}
function renderDetail(){
  const e=events.find(x=>x.id===activeEventId);
  if(!e){goHome();return;}
  $('breadcrumbName').textContent=e.name.toUpperCase();
  $('detailTitle').textContent=e.name;
  $('detailDescription').textContent=e.description||'Event information will be announced soon.';
  $('detailDate').textContent=formatDate(e.date,{weekday:'long',day:'numeric',month:'long',year:'numeric'});
  $('detailTime').textContent=e.time||'To be announced';
  $('detailVenue').textContent=e.venue||'Venue to be announced';

  const leaveBtn=$('leaveEventBtn');const deleteBtn=$('deleteEventBtn');
  leaveBtn.classList.toggle('hidden',!e.joined||e.owner);
  deleteBtn.classList.toggle('hidden',!e.owner);

  const teamPeople=Array.isArray(e.people)?e.people:[];
  const byRole=role=>teamPeople.filter(person=>String(person.role||'').toLowerCase()===role.toLowerCase());
  // The team is administered from Admin mode, and only by the account that created the event.
  const canManage=Boolean(e.owner)&&currentRole==='admin';
  document.querySelectorAll('[data-team-add]').forEach(button=>button.classList.toggle('hidden',!canManage));
  const avatarMarkup=(person,role)=>`<span class="person-chip${canManage?' person-chip-admin':''}">
      <button type="button" class="person-avatar-button ${role==='Host'?'host-avatar-button':role==='Coordinator'?'coordinator-avatar-button':'participant-avatar-button'}" data-person-name="${escapeHTML(person.name)}" data-person-email="${escapeHTML(person.email)}" data-person-role="${escapeHTML(role)}" aria-label="Show details for ${escapeHTML(person.name)}" title="${escapeHTML(person.name)}"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="3.5"></circle><path d="M5 20c.7-4 3-6 7-6s6.3 2 7 6"></path></svg><span class="sr-only">${escapeHTML(person.name)}</span></button>
      ${canManage&&!person.creator?`<button type="button" class="person-remove-button" data-remove-member="${escapeHTML(person.id)}" aria-label="Remove ${escapeHTML(person.name)} from the event" title="Remove from the event">×</button>`:''}
    </span>`;
  const renderTeam=(listId,role,emptyCopy)=>{
    const people=byRole(role);
    $(listId).innerHTML=people.map(person=>avatarMarkup(person,role)).join('')||`<span class="team-empty">${emptyCopy}</span>`;
  };
  renderTeam('hostList','Host','Hosts will be announced soon.');
  renderTeam('coordinatorList','Coordinator','Coordinators will be announced soon.');
  renderTeam('participantList','Participant','Nobody has joined this event yet.');

  const sessions=e.sessions||[];
  $('scheduleRows').innerHTML=sessions.map((s,index)=>`<tr class="schedule-table-row schedule-tone-${index%4}">
    <td class="activity-cell"><strong>${escapeHTML(s.name)}</strong><span>${escapeHTML(s.type||'Session')}</span></td>
    <td>${escapeHTML(formatDate(s.date,{day:'numeric',month:'short'}))}</td>
    <td class="table-time">${escapeHTML(s.start||'TBA')}<span>${escapeHTML(s.end||'')}</span></td>
    <td><span class="room-tag">${escapeHTML(s.room||'TBA')}</span></td>
    <td class="admin-table-col">${currentRole==='admin'?`<button class="row-delete" data-remove-session="${escapeHTML(s.id)}" title="Remove session" aria-label="Remove ${escapeHTML(s.name)}">×</button>`:''}</td>
  </tr>`).join('');
  $('emptySchedule').classList.toggle('hidden',sessions.length>0);
  if(currentRole==='admin')$('detailDescription').title='Admin preview';
}
function goHome(){activeEventId=null;$('detailView').classList.add('hidden');$('authView').classList.add('hidden');$('homeView').classList.remove('hidden');window.scrollTo({top:0,behavior:'smooth'});renderHome()}
const CREATE_FORM_HTML=$('eventForm').innerHTML;
async function showModal(){
  closeMobileMenu();
  await ensureOnline();
  if(!activeProfile()){showAuth('login');setNotice('loginNotice','Sign in to create and manage events.','error');return;}
  setRole('admin');
  const form=$('eventForm');form.innerHTML=CREATE_FORM_HTML;form.dataset.mode='create';form.onsubmit=null;
  $('modalTitle').textContent='Create an event';$('eventModal').classList.remove('hidden');
  form.reset();form.elements.date.value=new Date().toISOString().slice(0,10);form.elements.time.value='09:00';form.elements.name.focus();
}
function closeModal(){$('eventModal').classList.add('hidden')}
// Reads a raw event id or any link that ends with one, so a copied event link works too.
function parseEventReference(value){
  const raw=String(value||'').trim();
  if(!raw)return '';
  if(/^\d+$/.test(raw))return raw;
  const hash=raw.match(/#(\d+)\s*$/);
  if(hash)return hash[1];
  const tail=raw.replace(/\/+$/,'').split('/').pop()||'';
  return /^\d+$/.test(tail)?tail:'';
}
async function showJoinModal(){
  closeMobileMenu();
  await ensureOnline();
  if(!activeProfile()){showAuth('login');setNotice('loginNotice','Sign in to add events to your list.','error');return;}
  const form=$('joinForm');
  form.reset();
  $('joinModal').classList.remove('hidden');
  form.elements.reference.focus();
}
function closeJoinModal(){$('joinModal').classList.add('hidden')}
async function addEventToList(reference){
  const id=parseEventReference(reference);
  if(!id){showToast('Enter an event ID or a link that contains one.');return false;}
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(id)+'/join',{method:'POST'});
  if(!result.ok){
    showToast(result.status===404?'No event with that ID was found.':result.message||'The event could not be added.');
    return false;
  }
  await loadEvents();
  showToast('Event added to your list.');
  return true;
}
// Two different actions: only the creator deletes the event for everybody.
async function deleteEvent(id){
  const e=events.find(x=>x.id===id);
  if(!e||!e.owner)return;
  if(!confirm(`Delete “${e.name}” for everyone? This also removes it from the database.`))return;
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(id),{method:'DELETE'});
  if(!result.ok){showToast(result.status===403?'Only the creator can delete this event.':result.message||'The event could not be deleted.');return;}
  goHome();await loadEvents();showToast('The event was deleted.');
}
async function leaveEvent(id){
  const e=events.find(x=>x.id===id);
  if(!e)return;
  if(!confirm(`Remove “${e.name}” from your list? The event stays in the database for its creator.`))return;
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(id)+'/membership',{method:'DELETE'});
  if(!result.ok){showToast(result.message||'The event could not be removed from your list.');return;}
  goHome();await loadEvents();showToast('Removed from your list.');
}
$('eventGrid').addEventListener('click',ev=>{const open=ev.target.closest('[data-open]');const del=ev.target.closest('[data-delete]');const leave=ev.target.closest('[data-leave]');if(open){closeMobileMenu();openEvent(open.dataset.open);}if(del)deleteEvent(del.dataset.delete);if(leave)leaveEvent(leave.dataset.leave)});
$('scheduleRows').addEventListener('click',async ev=>{
  const btn=ev.target.closest('[data-remove-session]');
  if(!btn||currentRole!=='admin'||!activeEventId)return;
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(activeEventId)+
    '/activities/'+encodeURIComponent(btn.dataset.removeSession),{method:'DELETE'});
  if(!result.ok){showToast(result.message||'The session could not be removed.');return;}
  await loadEvents();renderDetail();showToast('Session removed.');
});
const createEventButton=$('createEventBtn');if(createEventButton)createEventButton.addEventListener('click',showModal);
const addEventButton=$('addEventBtn');if(addEventButton)addEventButton.addEventListener('click',showJoinModal);
$('closeJoinModal').addEventListener('click',closeJoinModal);
$('cancelJoinModal').addEventListener('click',closeJoinModal);
$('joinModal').addEventListener('click',e=>{if(e.target===$('joinModal'))closeJoinModal()});
$('joinForm').addEventListener('submit',async event=>{
  event.preventDefault();
  const form=event.currentTarget;
  const submit=form.querySelector('button[type="submit"]');
  setBusy(submit,true);
  const added=await addEventToList(form.elements.reference.value);
  setBusy(submit,false);
  if(added){closeJoinModal();form.reset();}
});
$('closeModal').addEventListener('click',closeModal);$('cancelModal').addEventListener('click',closeModal);$('eventModal').addEventListener('click',e=>{if(e.target===$('eventModal'))closeModal()});
$('eventForm').addEventListener('submit',async event=>{
  event.preventDefault();
  if(event.currentTarget.dataset.mode!=='create')return;
  const form=event.currentTarget;
  const data=new FormData(form);
  const submit=form.querySelector('button[type="submit"]');
  setBusy(submit,true);
  const result=await apiRequest('/api/v1/events',{method:'POST',body:{
    name:String(data.get('name')||'').trim(),
    description:String(data.get('description')||'').trim(),
    venue:String(data.get('venue')||'').trim(),
    date:String(data.get('date')||''),
    time:String(data.get('time')||'')
  }});
  setBusy(submit,false);
  if(!result.ok){
    showToast(result.status===401||result.status===403
      ? 'Sign in with the account that should host this event.'
      : result.message||'The event could not be created.');
    return;
  }
  const createdId=String(result.data?.id||'');
  closeModal();
  await loadEvents();
  if(createdId)openEvent(createdId);
  showToast('Event created and saved to the database.');
});
$('searchInput').addEventListener('input',renderHome);$('dateFilter').addEventListener('change',renderHome);$('roleSelect').addEventListener('change',e=>{setRole(e.target.value);showToast(e.target.value==='admin'?'Admin tools enabled.':'User view enabled.');});$('backHome').addEventListener('click',goHome);
// Mobile navigation: a dedicated menu is shown on phone-sized screens.
function closeMobileMenu(){const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');if(!menu||!toggle)return;menu.classList.add('hidden');toggle.setAttribute('aria-expanded','false');toggle.setAttribute('aria-label','Open menu');}
function toggleMobileMenu(){const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');const willOpen=menu.classList.contains('hidden');menu.classList.toggle('hidden',!willOpen);toggle.setAttribute('aria-expanded',String(willOpen));toggle.setAttribute('aria-label',willOpen?'Close menu':'Open menu');}
$('mobileMenuToggle').addEventListener('click',toggleMobileMenu);
$('mobileMenuClose').addEventListener('click',closeMobileMenu);
$('mobileMenu').addEventListener('click',event=>{const action=event.target.closest('[data-mobile-action]')?.dataset.mobileAction;if(!action)return;closeMobileMenu();if(action==='home'){goHome();$('eventsSectionAnchor')?.scrollIntoView({behavior:'smooth',block:'start'});}if(action==='join')showJoinModal();if(action==='create')showModal();if(action==='account')showAuth('choice');});
$('mobileRoleSelect').addEventListener('change',event=>{setRole(event.target.value);closeMobileMenu();showToast(event.target.value==='admin'?'Admin tools enabled.':'User view enabled.');});
document.addEventListener('click',event=>{const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');if(!menu.classList.contains('hidden')&&!menu.contains(event.target)&&!toggle.contains(event.target))closeMobileMenu();});
document.addEventListener('keydown',event=>{if(event.key==='Escape'){closeMobileMenu();closeJoinModal();closeModal();}});$('brandHome').addEventListener('click',e=>{e.preventDefault();goHome()});$('copyLinkBtn').addEventListener('click',async()=>{const url=location.href.split('#')[0]+'#'+activeEventId;try{await navigator.clipboard.writeText(url);showToast('Event link copied.')}catch{showToast('Copy is unavailable in this browser.')}});
$('leaveEventBtn').addEventListener('click',()=>{if(activeEventId)leaveEvent(activeEventId)});
$('deleteEventBtn').addEventListener('click',()=>{if(activeEventId)deleteEvent(activeEventId)});
// Admin quick-edit panel: opens from the gear button displayed in admin mode.
function addAdminTools(){const top=$('detailTitle').parentElement;const gear=document.createElement('button');gear.className='gear-button';gear.id='adminGear';gear.type='button';gear.title='Edit event';gear.textContent='⚙';top.appendChild(gear);gear.addEventListener('click',openAdminEditor)}
// One row of the repeatable session editor. Empty rows are ignored on save.
function sessionRowMarkup(fallbackDate,values){
  const v=values||{};
  return `<div class="session-row" data-session-row>
    <button type="button" class="remove-session-row" data-remove-session-row aria-label="Discard this session" title="Discard this session">×</button>
    <label>Session name<input name="sessionName" maxlength="255" placeholder="e.g. Opening keynote" value="${escapeHTML(v.name||'')}"></label>
    <div class="form-row"><label>Date<input name="sessionDate" type="date" value="${escapeHTML(v.date||fallbackDate)}"></label><label>Room<input name="room" maxlength="255" placeholder="Room name" value="${escapeHTML(v.room||'')}"></label></div>
    <div class="form-row"><label>Start<input name="start" type="time" value="${escapeHTML(v.start||'09:00')}"></label><label>End<input name="end" type="time" value="${escapeHTML(v.end||'10:00')}"></label></div>
  </div>`;
}
// An event can hold many activities, so the editor shows them all and lets the
// host queue as many new ones as needed in a single save.
function existingSessionMarkup(sessions){
  if(!sessions.length)return '<p class="modal-hint">No sessions yet. Add the first one below.</p>';
  return sessions.map(s=>`<div class="existing-session">
      <div class="existing-session-copy"><strong>${escapeHTML(s.name)}</strong><span>${escapeHTML(formatDate(s.date,{day:'numeric',month:'short'}))} · ${escapeHTML(s.start||'TBA')}${s.end?'–'+escapeHTML(s.end):''} · ${escapeHTML(s.room||'TBA')}</span></div>
      <label class="existing-session-remove" title="Remove this session when saving"><input type="checkbox" name="removeSession" value="${escapeHTML(s.id)}" /> Remove</label>
    </div>`).join('');
}
function openAdminEditor(){
  const e=events.find(x=>x.id===activeEventId);
  if(!e)return;
  const form=$('eventForm');
  form.dataset.mode='edit';
  $('modalTitle').textContent='Manage event';
  const sessions=e.sessions||[];
  form.innerHTML=`<label>Event name<input name="name" required maxlength="70" value="${escapeHTML(e.name)}"></label>
    <label>Description<textarea name="description" rows="3">${escapeHTML(e.description)}</textarea></label>
    <div class="form-row"><label>Date<input name="date" type="date" required value="${escapeHTML(e.date)}"></label><label>Start time<input name="time" type="time" required value="${escapeHTML(e.time)}"></label></div>
    <label>Venue<input name="venue" required value="${escapeHTML(e.venue)}"></label>
    <div class="admin-session-editor"><div class="eyebrow">SCHEDULE SESSIONS</div>
      <div class="existing-sessions">${existingSessionMarkup(sessions)}</div>
      <div class="session-rows" id="sessionRows"></div>
      <button type="button" class="button button-ghost add-session-button" id="addSessionRow" type="button">+ Add another session</button>
    </div>
    <div class="modal-actions"><button type="button" class="button button-ghost" id="cancelEdit">Cancel</button><button type="submit" class="button button-primary">Save changes →</button></div>`;
  const rows=$('sessionRows');
  const addRow=values=>{rows.insertAdjacentHTML('beforeend',sessionRowMarkup(e.date,values));};
  addRow();
  $('addSessionRow').addEventListener('click',()=>{
    addRow();
    const added=rows.lastElementChild;
    added?.querySelector('input[name="sessionName"]')?.focus();
    added?.scrollIntoView({behavior:'smooth',block:'nearest'});
  });
  rows.addEventListener('click',event=>{
    const remove=event.target.closest('[data-remove-session-row]');
    if(!remove)return;
    const row=remove.closest('[data-session-row]');
    // Keep one blank row so the form never loses the place to type a session.
    if(rows.children.length===1)row.querySelectorAll('input').forEach(input=>{if(input.type!=='time')input.value='';});
    else row.remove();
  });
  const collectRows=()=>[...rows.querySelectorAll('[data-session-row]')].map(row=>{
    const read=name=>String(row.querySelector(`[name="${name}"]`)?.value||'').trim();
    return {name:read('sessionName'),room:read('room'),date:read('sessionDate'),start:read('start'),end:read('end')};
  }).filter(session=>session.name);
  const resetForm=()=>{closeModal();form.onsubmit=null;form.dataset.mode='create';form.innerHTML=CREATE_FORM_HTML;};
  form.onsubmit=async ev=>{
    ev.preventDefault();
    const data=new FormData(form);
    const submit=form.querySelector('button[type="submit"]');
    const body={
      name:String(data.get('name')||'').trim(),
      description:String(data.get('description')||'').trim(),
      venue:String(data.get('venue')||'').trim(),
      date:String(data.get('date')||''),
      time:String(data.get('time')||'')
    };
    const pending=collectRows();
    const backwards=pending.find(session=>session.end&&session.end<=session.start);
    if(backwards){showToast(`“${backwards.name}” must end after it starts.`);return;}
    const removeIds=data.getAll('removeSession').map(String);
    setBusy(submit,true);
    const saved=await apiRequest('/api/v1/events/'+encodeURIComponent(e.id),{method:'PUT',body});
    if(!saved.ok){setBusy(submit,false);showToast(saved.message||'The event could not be saved.');return;}
    for(const activityId of removeIds){
      const removed=await apiRequest('/api/v1/events/'+encodeURIComponent(e.id)+'/activities/'+encodeURIComponent(activityId),{method:'DELETE'});
      if(!removed.ok){setBusy(submit,false);showToast(removed.message||'A session could not be removed.');return;}
    }
    for(const session of pending){
      const activity=await apiRequest('/api/v1/events/'+encodeURIComponent(e.id)+'/activities',{method:'POST',body:{
        name:session.name,
        location:session.room||'To be announced',
        date:session.date||body.date,
        start:session.start||'09:00',
        end:session.end||''
      }});
      if(!activity.ok){setBusy(submit,false);showToast(activity.message||'The session could not be added.');return;}
    }
    setBusy(submit,false);
    resetForm();
    await loadEvents();
    renderDetail();
    const saved0=[];
    if(pending.length)saved0.push(pending.length===1?'1 session':pending.length+' sessions');
    if(removeIds.length)saved0.push(removeIds.length+' removed');
    showToast(saved0.length
      ? 'Event saved with '+saved0.join(' and ')+'.'
      : 'Event details saved to the database.');
  };
  $('eventModal').classList.remove('hidden');
  $('cancelEdit').addEventListener('click',resetForm);
  form.elements.name.focus();
}
const originalRenderDetail=renderDetail;
renderDetail=function(){
  originalRenderDetail();
  const old=$('adminGear');
  if(old)old.remove();
  if(currentRole==='admin'&&activeEventId){
    const heading=$('detailTitle').parentElement;
    const gear=document.createElement('button');
    gear.className='gear-button';gear.id='adminGear';gear.type='button';gear.title='Edit event';gear.setAttribute('aria-label','Edit event');gear.textContent='⚙';
    heading.appendChild(gear);
    gear.addEventListener('click',openAdminEditor);
  }
};

function openPersonModal(name,role){
  const normalRole=role==='Coordinator'?'EVENT COORDINATOR':role==='Participant'?'EVENT PARTICIPANT':'EVENT HOST';
  $('personRole').textContent=normalRole;
  $('personName').textContent=name;
  $('personAvatar').textContent=initials(name);
  $('personDescription').textContent=role==='Coordinator'
    ? 'Coordinates the event programme and helps organise the event activities.'
    : role==='Participant'
      ? 'Takes part in the event programme and its activities.'
      : 'Welcomes participants and represents the event team during the programme.';
  $('personModal').classList.remove('hidden');
}
function closePersonModal(){$('personModal').classList.add('hidden');}
document.querySelector('.team-grid').addEventListener('click',event=>{
  const add=event.target.closest('[data-team-add]');
  if(add){openTeamPicker(add.dataset.teamAdd);return;}
  const remove=event.target.closest('[data-remove-member]');
  if(remove){removeMember(remove.dataset.removeMember);return;}
  const button=event.target.closest('[data-person-name]');
  if(button)openPersonModal(button.dataset.personName,button.dataset.personRole);
});
$('closePersonModal').addEventListener('click',closePersonModal);
$('personModal').addEventListener('click',event=>{if(event.target===$('personModal'))closePersonModal();});
document.addEventListener('keydown',event=>{if(event.key==='Escape'){closeMobileMenu();closePersonModal();closeTeamPicker();}});

// --- Event team: the creator searches accounts and assigns roles -------------
let teamPickerRole='Coordinator';
let teamSearchTimer;
let teamSearchHits=[];

function openTeamPicker(role){
  closeMobileMenu();
  const e=events.find(x=>x.id===activeEventId);
  if(!e){return;}
  if(!e.owner){showToast('Only the creator can change the event team.');return;}
  teamPickerRole=role||'Coordinator';
  teamSearchHits=[];
  $('teamRoleSelect').value=teamPickerRole;
  $('teamModalTitle').textContent='Add a '+teamPickerRole.toLowerCase();
  $('teamSearch').value='';
  $('teamResults').innerHTML='<p class="team-results-empty">Type at least two characters to search the accounts saved in the database.</p>';
  $('teamModal').classList.remove('hidden');
  $('teamSearch').focus();
}
function closeTeamPicker(){
  clearTimeout(teamSearchTimer);
  $('teamModal').classList.add('hidden');
}
function teamResultsMarkup(){
  if(!teamSearchHits.length){
    return '<p class="team-results-empty">No account matches that search.</p>';
  }
  const e=events.find(x=>x.id===activeEventId)||{people:[]};
  const members=new Map((e.people||[]).map(person=>[String(person.id),person]));
  return teamSearchHits.map(person=>{
    const id=String(person.id);
    const member=members.get(id);
    const verb=member?'Move to ':'Add as ';
    return `<div class="team-result${member?' team-result-current':''}">
      <div class="team-result-copy"><strong>${escapeHTML(person.name)}</strong><span>${escapeHTML(person.email)}</span>${member?`<span>Currently ${escapeHTML(member.role)}</span>`:''}</div>
      <div class="team-result-actions">
        <button type="button" data-add-member="${escapeHTML(id)}">${verb}${escapeHTML(teamPickerRole)}</button>
        ${member&&!member.creator?`<button type="button" class="team-result-remove" data-drop-member="${escapeHTML(id)}">Remove</button>`:''}
      </div>
    </div>`;
  }).join('');
}
async function runTeamSearch(){
  const eventId=activeEventId;
  if(!eventId)return;
  const query=$('teamSearch').value.trim();
  if(query.length<2){
    teamSearchHits=[];
    $('teamResults').innerHTML='<p class="team-results-empty">Type at least two characters to search the accounts saved in the database.</p>';
    return;
  }
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(eventId)+'/people?query='+encodeURIComponent(query));
  if(!result.ok){
    teamSearchHits=[];
    $('teamResults').innerHTML=`<p class="team-results-empty">${escapeHTML(result.status===403?'Only the event creator can search for people.':result.message||'People could not be loaded.')}</p>`;
    return;
  }
  teamSearchHits=Array.isArray(result.data)?result.data:[];
  $('teamResults').innerHTML=teamResultsMarkup();
}
async function assignMember(userId,role){
  if(!activeEventId)return false;
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(activeEventId)+
    '/members/'+encodeURIComponent(userId),{method:'PUT',body:{role}});
  if(!result.ok){
    showToast(result.status===403?'Only the creator can change the event team.':result.message||'That person could not be added.');
    return false;
  }
  await loadEvents();
  return true;
}
async function removeMember(userId){
  if(!activeEventId)return;
  const e=events.find(x=>x.id===activeEventId);
  const person=(e?.people||[]).find(member=>String(member.id)===String(userId));
  if(!confirm(`Remove ${person?.name||'this person'} from the event team? The event and its other members stay as they are.`))return;
  const result=await apiRequest('/api/v1/events/'+encodeURIComponent(activeEventId)+
    '/members/'+encodeURIComponent(userId),{method:'DELETE'});
  if(!result.ok){
    showToast(result.status===403?'Only the creator can change the event team.':result.message||'That person could not be removed.');
    return;
  }
  await loadEvents();
  if(!$('teamModal').classList.contains('hidden'))$('teamResults').innerHTML=teamResultsMarkup();
  showToast('Removed from the event team.');
}
$('teamRoleSelect').addEventListener('change',event=>{
  teamPickerRole=event.target.value;
  $('teamModalTitle').textContent='Add a '+teamPickerRole.toLowerCase();
  $('teamResults').innerHTML=teamSearchHits.length?teamResultsMarkup():$('teamResults').innerHTML;
});
$('teamSearch').addEventListener('input',()=>{
  clearTimeout(teamSearchTimer);
  teamSearchTimer=setTimeout(runTeamSearch,250);
});
$('teamResults').addEventListener('click',async event=>{
  const add=event.target.closest('[data-add-member]');
  if(add){
    const person=teamSearchHits.find(hit=>String(hit.id)===add.dataset.addMember);
    const done=await assignMember(add.dataset.addMember,teamPickerRole);
    if(done){
      $('teamResults').innerHTML=teamResultsMarkup();
      showToast(`${person?.name||'That person'} is now a ${teamPickerRole.toLowerCase()}.`);
    }
    return;
  }
  const drop=event.target.closest('[data-drop-member]');
  if(drop)await removeMember(drop.dataset.dropMember);
});
$('closeTeamModal').addEventListener('click',closeTeamPicker);
$('cancelTeamModal').addEventListener('click',closeTeamPicker);
$('teamModal').addEventListener('click',event=>{if(event.target===$('teamModal'))closeTeamPicker();});



// Authentication is handled by the Spring Boot API on this origin, so the
// HttpOnly refresh cookie stays first-party. Only the short-lived access token
// is kept in this tab.
const ACCESS_TOKEN_KEY = 'gather_access_token_v1';
const PROFILE_KEY = 'gather_profile_v1';
const normalizeEmail = value => String(value || '').trim().toLowerCase();
let accessToken = readStoredToken();

function readStoredToken() {
  try { return sessionStorage.getItem(ACCESS_TOKEN_KEY) || ''; } catch { return ''; }
}
function storeAccessToken(token) {
  accessToken = token || '';
  try {
    if (accessToken) sessionStorage.setItem(ACCESS_TOKEN_KEY, accessToken);
    else sessionStorage.removeItem(ACCESS_TOKEN_KEY);
  } catch { /* private mode: keep the token in memory only */ }
}
function readProfile() {
  try { return JSON.parse(localStorage.getItem(PROFILE_KEY) || 'null'); } catch { return null; }
}
function storeProfile(profile) {
  try { localStorage.setItem(PROFILE_KEY, JSON.stringify(profile)); } catch { /* ignore */ }
}
// The refresh cookie is HttpOnly, so a flag records whether this browser ever got one.
const SESSION_MARKER_KEY = 'gather_session_v1';
function markSession() {
  try { localStorage.setItem(SESSION_MARKER_KEY, '1'); } catch { /* ignore */ }
}
function hasSessionMarker() {
  try { return localStorage.getItem(SESSION_MARKER_KEY) === '1'; } catch { return false; }
}
function decodeJwtPayload(token) {
  try {
    const segment = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = segment.padEnd(segment.length + (4 - segment.length % 4) % 4, '=');
    const bytes = Uint8Array.from(atob(padded), character => character.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch { return null; }
}
// A stored name is not a session: only a live access token means the caller is signed in.
function liveTokenPayload() {
  const payload = accessToken ? decodeJwtPayload(accessToken) : null;
  return payload?.exp && payload.exp * 1000 > Date.now() ? payload : null;
}
// Keeps a long-open tab usable instead of asking the user to sign in again.
async function ensureOnline() {
  if (liveTokenPayload()) return;
  if (hasSessionMarker()) await refreshAccessToken();
}
function startTokenKeepAlive() {
  setInterval(() => {
    const payload = accessToken ? decodeJwtPayload(accessToken) : null;
    const expiresSoon = !payload?.exp || payload.exp * 1000 - Date.now() < 120000;
    if (expiresSoon && hasSessionMarker()) refreshAccessToken();
  }, 60000);
}
function readCookie(name) {
  return document.cookie.split('; ').reduce((found, part) => {
    const index = part.indexOf('=');
    return index > -1 && part.slice(0, index) === name ? decodeURIComponent(part.slice(index + 1)) : found;
  }, '');
}
async function csrfToken() {
  try {
    const response = await fetch('/api/v1/auth/csrf', { credentials: 'include' });
    const payload = await response.json();
    return payload?.data?.token || readCookie('XSRF-TOKEN');
  } catch { return readCookie('XSRF-TOKEN'); }
}
async function apiRequest(path, { method = 'GET', body, csrf = false, retryOnUnauthorized = true } = {}) {
  const send = async () => {
    const headers = {};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (accessToken) headers.Authorization = 'Bearer ' + accessToken;
    if (csrf) headers['X-XSRF-TOKEN'] = await csrfToken();
    try {
      return await fetch(path, {
        method,
        headers,
        credentials: 'include',
        body: body === undefined ? undefined : JSON.stringify(body)
      });
    } catch {
      return null;
    }
  };
  let response = await send();
  if (!response) {
    return { ok: false, status: 0, message: 'Cannot reach the server. Make sure the application is running.' };
  }
  // A short-lived access token can expire while the tab stays open. Refresh it once
  // and replay the call instead of making the user sign in again.
  if (response.status === 401 && retryOnUnauthorized && hasSessionMarker()) {
    if (await refreshAccessToken()) response = await send();
  }
  let payload = null;
  try { payload = await response.json(); } catch { /* empty or non-JSON body */ }
  return {
    ok: response.ok,
    status: response.status,
    message: payload?.message || '',
    data: payload?.data ?? null
  };
}
function setBusy(button, busy) {
  if (!button) return;
  button.disabled = busy;
  button.setAttribute('aria-busy', String(busy));
}
function setNotice(id, message, kind) {
  const element = $(id);
  if (!element) return;
  element.textContent = message || '';
  element.classList.toggle('hidden', !message);
  element.classList.toggle('is-error', kind === 'error');
  element.classList.toggle('is-success', kind === 'success');
}
function setAuthPage(page) {
  const panels = {
    choice: 'authChoice',
    login: 'loginPanel',
    signup: 'signupPanel',
    reset: 'resetPanel',
    newPassword: 'newPasswordPanel',
    account: 'accountPanel'
  };
  Object.entries(panels).forEach(([name, id]) => $(id)?.classList.toggle('hidden', name !== page));
  $('authView').classList.remove('hidden');
  $('homeView').classList.add('hidden');
  $('detailView').classList.add('hidden');
  window.scrollTo({ top: 0, behavior: 'smooth' });
}
function activeProfile() {
  const email = liveTokenPayload()?.sub || '';
  if (!email) return null;
  const stored = readProfile();
  return { email, name: stored?.email === email ? stored?.name || '' : '' };
}
function syncAccountButtonLabel() {
  const button = $('accountButton');
  if (!button) return;
  const signedIn = Boolean(activeProfile());
  button.textContent = signedIn ? 'Account' : 'Login';
  button.setAttribute('aria-label', signedIn ? 'Open account options' : 'Open Login and Sign up');
}
function showAuth(page = 'choice') {
  closeMobileMenu();
  activeEventId = null;
  setAuthPage(page);
  syncAccountButtonLabel();
}
function showAccountPanel() {
  const profile = activeProfile();
  $('accountPanelName').textContent = profile?.name ? profile.name : 'You are signed in';
  $('accountPanelEmail').textContent = profile?.email || '';
  setAuthPage('account');
  syncAccountButtonLabel();
}
function clearSession() {
  storeAccessToken('');
  try {
    localStorage.removeItem(PROFILE_KEY);
    localStorage.removeItem(SESSION_MARKER_KEY);
  } catch { /* ignore */ }
  syncAccountButtonLabel();
  renderHome();
}

$('accountButton').addEventListener('click', () => {
  if (activeProfile()) showAccountPanel();
  else showAuth('choice');
});
$('authBackHome').addEventListener('click', goHome);
$('goLogin').addEventListener('click', () => setAuthPage('login'));
$('goSignup').addEventListener('click', () => setAuthPage('signup'));
$('loginToSignup').addEventListener('click', () => setAuthPage('signup'));
$('signupToLogin').addEventListener('click', () => setAuthPage('login'));
$('resetBackToLogin').addEventListener('click', () => setAuthPage('login'));
$('newPasswordBackToLogin').addEventListener('click', () => setAuthPage('login'));
$('accountGoHome').addEventListener('click', goHome);
$('forgotPasswordBtn').addEventListener('click', () => {
  $('resetForm').elements.email.value = normalizeEmail($('loginForm').elements.email.value);
  setNotice('loginNotice', '');
  setAuthPage('reset');
});

$('signupForm').addEventListener('submit', async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const data = new FormData(form);
  const name = String(data.get('name') || '').trim();
  const email = normalizeEmail(data.get('email'));
  const password = String(data.get('password') ?? '');
  const confirm = String(data.get('confirmPassword') ?? '');
  const submit = form.querySelector('button[type="submit"]');
  setNotice('signupNotice', '');
  if (password !== confirm) { setNotice('signupNotice', 'Your passwords do not match.', 'error'); return; }
  setBusy(submit, true);
  const result = await apiRequest('/api/v1/auth/register', { method: 'POST', body: { email, name, password } });
  setBusy(submit, false);
  if (result.ok) {
    // Registration does not sign the user in, so no token or profile is stored here.
    form.reset();
    $('loginForm').elements.email.value = email;
    setNotice('signupNotice',
      'Account created. Log in now with ' + email + '.', 'success');
    setAuthPage('login');
    setNotice('loginNotice', 'Account created. Enter your password to sign in.', 'success');
    return;
  }
  if (result.status === 409) {
    setNotice('signupNotice', 'This email already has an account. Try logging in instead.', 'error');
    return;
  }
  setNotice('signupNotice', result.message || 'Registration failed. Check the form and try again.', 'error');
});

$('loginForm').addEventListener('submit', async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const data = new FormData(form);
  const email = normalizeEmail(data.get('email'));
  const password = String(data.get('password') ?? '');
  const submit = form.querySelector('button[type="submit"]');
  setNotice('loginNotice', '');
  setBusy(submit, true);
  const result = await apiRequest('/api/v1/auth/login', { method: 'POST', body: { email, password } });
  setBusy(submit, false);
  if (result.ok) {
    storeAccessToken(result.data?.accessToken);
    markSession();
    storeProfile({ email, name: readProfile()?.email === email ? readProfile()?.name || '' : '' });
    form.reset();
    await loadEvents();
    showAccountPanel();
    showToast('Welcome back!');
    return;
  }
  if (result.status === 401) {
    setNotice('loginNotice', 'Wrong email or password. Use “Forgot password?” if you need a reset link.', 'error');
    return;
  }
  setNotice('loginNotice', result.message || 'Login failed. Try again.', 'error');
});

$('resetForm').addEventListener('submit', async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const email = normalizeEmail(new FormData(form).get('email'));
  const submit = form.querySelector('button[type="submit"]');
  setBusy(submit, true);
  const result = await apiRequest('/api/v1/auth/forgot-password', { method: 'POST', body: { email } });
  setBusy(submit, false);
  setNotice('loginNotice', result.ok
    ? 'If the address exists, a reset link was printed in the server console.'
    : result.message || 'The reset link could not be requested. Try again shortly.',
    result.ok ? 'success' : 'error');
  form.reset();
  setAuthPage('login');
});

$('newPasswordForm').addEventListener('submit', async event => {
  event.preventDefault();
  const form = event.currentTarget;
  const data = new FormData(form);
  const token = String(data.get('token') || '').trim();
  const newPassword = String(data.get('password') ?? '');
  const confirm = String(data.get('confirmPassword') ?? '');
  const submit = form.querySelector('button[type="submit"]');
  if (newPassword !== confirm) { showToast('Your new passwords do not match.'); return; }
  setBusy(submit, true);
  const result = await apiRequest('/api/v1/auth/reset-password', { method: 'POST', body: { token, newPassword } });
  setBusy(submit, false);
  if (result.ok) {
    form.reset();
    setNotice('loginNotice', 'Password updated. You can log in with the new password.', 'success');
    clearQueryParams();
    setAuthPage('login');
    return;
  }
  showToast(result.status === 401
    ? 'This reset link is invalid or has expired. Request a new one.'
    : result.message || 'The password could not be updated.');
});

$('accountLogout').addEventListener('click', async () => {
  await apiRequest('/api/v1/auth/logout', { method: 'POST', csrf: true, retryOnUnauthorized: false });
  clearSession();
  goHome();
  await loadEvents();
  showToast('You have been logged out.');
});

function clearQueryParams() {
  if (!AUTH_ENTRY_ROUTES.includes(location.pathname) && !location.search) return;
  history.replaceState({}, document.title, '/');
}
const AUTH_ENTRY_ROUTES = ['/reset-password'];

async function handleResetLink(token) {
  setAuthPage('newPassword');
  $('newPasswordForm').elements.token.value = token;
  const check = await apiRequest('/api/v1/auth/reset-password/validate?token=' + encodeURIComponent(token));
  if (!check.ok || check.data?.used) {
    showToast('This reset link is invalid or has expired. Request a new one.');
    setAuthPage('reset');
  }
}

async function refreshAccessToken() {
  const result = await apiRequest('/api/v1/auth/refresh', { method: 'POST', csrf: true, retryOnUnauthorized: false });
  if (result.ok && result.data?.accessToken) {
    storeAccessToken(result.data.accessToken);
    markSession();
    return true;
  }
  clearSession();
  return false;
}

async function bootstrapAuth() {
  const token = new URLSearchParams(location.search).get('token');
  if (location.pathname === '/reset-password' && token) {
    await handleResetLink(token);
    clearQueryParams();
    return;
  }
  const stillValid = Boolean(liveTokenPayload());
  if (!stillValid && hasSessionMarker()) await refreshAccessToken();
  syncAccountButtonLabel();
}

// A shared event link is "#<eventId>". Opening it adds the event to the caller's
// list when it is not there yet, then shows it.
async function openEventFromLink() {
  const id = parseEventReference(location.hash);
  if (!id || !activeProfile()) return;
  const result = await apiRequest('/api/v1/events/' + encodeURIComponent(id) + '/join', { method: 'POST' });
  if (!result.ok) {
    showToast(result.status === 404 ? 'That event link does not point to an event.' : result.message || 'The event could not be opened.');
    history.replaceState({}, document.title, location.pathname);
    return;
  }
  await loadEvents();
  openEvent(id);
}

// The hash also changes when a link is pasted on an already loaded page.
window.addEventListener('hashchange', () => { openEventFromLink(); });

syncAccountButtonLabel();
renderHome();
setRole('user');
bootstrapAuth().then(() => loadEvents().then(openEventFromLink));
startTokenKeepAlive();
