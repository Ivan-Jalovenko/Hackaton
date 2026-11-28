const STORAGE_KEY = 'gather_events_v1';
const initialEvents = [
  {id:'tech-forward',name:'Tech Forward',category:'Conference',date:'2027-05-12',time:'09:00',venue:'BCT1 Aurel · Košice',description:'A day for curious minds, bold ideas and the people building what comes next. Explore the programme, meet the community and move ideas forward.',sessions:[{id:'s1',name:'Main programme',type:'Opening & keynote',date:'2027-05-12',start:'09:00',end:'11:00',room:'BCT1 Aurel'},{id:'s2',name:'Breakout room session 1',type:'Interactive session',date:'2027-05-12',start:'11:00',end:'12:00',room:'Congress Hall'},{id:'s3',name:'Breakout room session 2',type:'Interactive session',date:'2027-05-12',start:'11:00',end:'12:00',room:'G.0.31'},{id:'s4',name:'Lunch break',type:'Networking & refreshment',date:'2027-05-12',start:'12:00',end:'13:00',room:'BCT2 Canteen Platz'}],hosts:[{name:'Alexandra Kostelnikova',role:'Host'},{name:'Robert Ondejka',role:'Coordinator'}],admins:['Alexandra Kostelnikova'],help:'events@example.com',owner:true},
  {id:'design-summit',name:'Design Summit 2027',category:'Workshop',date:'2027-06-04',time:'10:00',venue:'Creative Hub · Košice',description:'A practical gathering for designers, makers and creative thinkers. Share ideas, learn new methods and connect with the local design community.',sessions:[{id:'d1',name:'Welcome & inspiration',type:'Opening',date:'2027-06-04',start:'10:00',end:'11:00',room:'Studio A'},{id:'d2',name:'Design systems workshop',type:'Workshop',date:'2027-06-04',start:'11:15',end:'13:00',room:'Studio B'}],hosts:[{name:'Mia Novak',role:'Host'},{name:'Peter Urban',role:'Coordinator'}],admins:['Mia Novak'],help:'design@example.com',owner:false},
  {id:'ai-innovation',name:'AI Innovation Day',category:'Meetup',date:'2027-06-18',time:'09:30',venue:'TUKE · Košice',description:'Discover useful applications of artificial intelligence, hear from practitioners and exchange perspectives on the future of technology.',sessions:[{id:'a1',name:'AI in practice',type:'Talk',date:'2027-06-18',start:'09:30',end:'10:30',room:'Aula Maxima'},{id:'a2',name:'Responsible AI discussion',type:'Panel',date:'2027-06-18',start:'11:00',end:'12:00',room:'B202'}],hosts:[{name:'Daniel Horváth',role:'Host'}],admins:['Daniel Horváth'],help:'hello@example.com',owner:false}
];
let events = loadEvents();
let activeEventId = null;
let currentRole = 'user';
let toastTimer;
const $ = id => document.getElementById(id);
function loadEvents(){try{const saved=localStorage.getItem(STORAGE_KEY);return saved?JSON.parse(saved):structuredClone(initialEvents)}catch{return structuredClone(initialEvents)}}
function save(){localStorage.setItem(STORAGE_KEY,JSON.stringify(events))}
function escapeHTML(value=''){return String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function formatDate(value,opts={day:'numeric',month:'short',year:'numeric'}){if(!value)return 'Date to be announced';const d=new Date(value+'T12:00:00');return Number.isNaN(d.getTime())?value:new Intl.DateTimeFormat('en-GB',opts).format(d)}
function initials(name){return name.split(/\s+/).map(x=>x[0]).slice(0,2).join('').toUpperCase()}
function showToast(message){const el=$('toast');el.textContent=message;el.classList.add('show');clearTimeout(toastTimer);toastTimer=setTimeout(()=>el.classList.remove('show'),2600)}
function setRole(role){currentRole=role;document.body.classList.toggle('is-admin',role==='admin');$('roleSelect').value=role;if($('mobileRoleSelect'))$('mobileRoleSelect').value=role;if(activeEventId)renderDetail();}
function renderHome(){
  const query=$('searchInput').value.trim().toLowerCase();
  const filter=$('dateFilter').value;
  const shown=events.filter(e=>(e.name+' '+e.description+' '+e.venue+' '+(e.category||'')).toLowerCase().includes(query)&&(filter==='all'||e.date>=new Date().toISOString().slice(0,10)));
  $('eventGrid').innerHTML=shown.map((e,i)=>`<article class="event-card">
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
    ${e.owner?`<button type="button" class="delete-link delete-link-floating" data-delete="${escapeHTML(e.id)}" title="Delete your event">Remove ×</button>`:''}
  </article>`).join('');
  if(!shown.length)$('eventGrid').innerHTML='<div class="empty-state">No events found. Try another search.</div>';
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
  $('helpLink').href='mailto:'+(e.help||'hello@gather.events');
  $('helpLink').textContent=(e.help||'hello@gather.events')+' ↗';

  const hosts=(e.hosts||[]).filter(person=>String(person.role||'Host').toLowerCase().includes('host'));
  const coordinators=(e.hosts||[]).filter(person=>String(person.role||'').toLowerCase().includes('coordinator'));
  const avatarMarkup=(person,role,index)=>`<button type="button" class="person-avatar-button ${role==='Host'?'host-avatar-button':'coordinator-avatar-button'}" data-person-name="${escapeHTML(person.name)}" data-person-role="${escapeHTML(role)}" aria-label="Show details for ${escapeHTML(person.name)}" title="Show profile"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="3.5"></circle><path d="M5 20c.7-4 3-6 7-6s6.3 2 7 6"></path></svg><span class="sr-only">${escapeHTML(person.name)}</span></button>`;
  $('hostList').innerHTML=hosts.map((person,index)=>avatarMarkup(person,'Host',index)).join('')||'<span class="team-empty">Hosts will be announced soon.</span>';
  $('coordinatorList').innerHTML=coordinators.map((person,index)=>avatarMarkup(person,'Coordinator',index)).join('')||'<span class="team-empty">Coordinators will be announced soon.</span>';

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
function showModal(){closeMobileMenu();if(currentRole!=='admin'){setRole('admin');showToast('Admin view enabled for this prototype.');} const form=$('eventForm');form.innerHTML=CREATE_FORM_HTML;form.dataset.mode='create';form.onsubmit=null;$('modalTitle').textContent='Create an event';$('eventModal').classList.remove('hidden');form.reset();form.elements.date.value=new Date().toISOString().slice(0,10);form.elements.time.value='09:00';form.elements.name.focus()}
function closeModal(){$('eventModal').classList.add('hidden')}
function deleteEvent(id){const e=events.find(x=>x.id===id);if(!e||!e.owner)return;if(!confirm(`Remove “${e.name}” from your event list?`))return;events=events.filter(x=>x.id!==id);save();renderHome();showToast('Your event was removed.');}
$('eventGrid').addEventListener('click',ev=>{const open=ev.target.closest('[data-open]');const del=ev.target.closest('[data-delete]');if(open){closeMobileMenu();openEvent(open.dataset.open);}if(del)deleteEvent(del.dataset.delete)});
$('scheduleRows').addEventListener('click',ev=>{const btn=ev.target.closest('[data-remove-session]');if(!btn||currentRole!=='admin')return;const e=events.find(x=>x.id===activeEventId);e.sessions=e.sessions.filter(s=>s.id!==btn.dataset.removeSession);save();renderDetail();showToast('Session removed.');});
const createEventButton=$('createEventBtn');if(createEventButton)createEventButton.addEventListener('click',showModal);$('closeModal').addEventListener('click',closeModal);$('cancelModal').addEventListener('click',closeModal);$('eventModal').addEventListener('click',e=>{if(e.target===$('eventModal'))closeModal()});$('eventForm').addEventListener('submit',e=>{if(e.currentTarget.dataset.mode!=='create')return;e.preventDefault();const f=new FormData(e.currentTarget);const event={id:'event-'+Date.now(),name:f.get('name').trim(),description:f.get('description').trim(),date:f.get('date'),time:f.get('time'),venue:f.get('venue').trim(),category:f.get('category'),sessions:[],hosts:[],admins:[],help:'hello@example.com',owner:true};events.unshift(event);save();closeModal();renderHome();openEvent(event.id);showToast('Event created. You can now manage it.');});
$('searchInput').addEventListener('input',renderHome);$('dateFilter').addEventListener('change',renderHome);$('roleSelect').addEventListener('change',e=>{setRole(e.target.value);showToast(e.target.value==='admin'?'Admin tools enabled.':'User view enabled.');});$('backHome').addEventListener('click',goHome);
// Mobile navigation: a dedicated menu is shown on phone-sized screens.
function closeMobileMenu(){const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');if(!menu||!toggle)return;menu.classList.add('hidden');toggle.setAttribute('aria-expanded','false');toggle.setAttribute('aria-label','Open menu');}
function toggleMobileMenu(){const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');const willOpen=menu.classList.contains('hidden');menu.classList.toggle('hidden',!willOpen);toggle.setAttribute('aria-expanded',String(willOpen));toggle.setAttribute('aria-label',willOpen?'Close menu':'Open menu');}
$('mobileMenuToggle').addEventListener('click',toggleMobileMenu);
$('mobileMenuClose').addEventListener('click',closeMobileMenu);
$('mobileMenu').addEventListener('click',event=>{const action=event.target.closest('[data-mobile-action]')?.dataset.mobileAction;if(!action)return;closeMobileMenu();if(action==='home'){goHome();$('eventsSectionAnchor')?.scrollIntoView({behavior:'smooth',block:'start'});}if(action==='create')showModal();if(action==='account')showAuth('choice');});
$('mobileRoleSelect').addEventListener('change',event=>{setRole(event.target.value);closeMobileMenu();showToast(event.target.value==='admin'?'Admin tools enabled.':'User view enabled.');});
document.addEventListener('click',event=>{const menu=$('mobileMenu');const toggle=$('mobileMenuToggle');if(!menu.classList.contains('hidden')&&!menu.contains(event.target)&&!toggle.contains(event.target))closeMobileMenu();});
document.addEventListener('keydown',event=>{if(event.key==='Escape')closeMobileMenu();});$('brandHome').addEventListener('click',e=>{e.preventDefault();goHome()});$('copyLinkBtn').addEventListener('click',async()=>{const url=location.href.split('#')[0]+'#'+activeEventId;try{await navigator.clipboard.writeText(url);showToast('Event link copied.')}catch{showToast('Copy is unavailable in this browser.')}});
// Admin quick-edit panel: opens from the gear button displayed in admin mode.
function addAdminTools(){const top=$('detailTitle').parentElement;const gear=document.createElement('button');gear.className='gear-button';gear.id='adminGear';gear.type='button';gear.title='Edit event';gear.textContent='⚙';top.appendChild(gear);gear.addEventListener('click',openAdminEditor)}
function openAdminEditor(){const e=events.find(x=>x.id===activeEventId);if(!e)return;const modal=$('eventModal');const form=$('eventForm');form.dataset.mode='edit';$('modalTitle').textContent='Manage event';form.innerHTML=`<label>Event name<input name="name" required value="${escapeHTML(e.name)}"></label><label>Description<textarea name="description" rows="3" required>${escapeHTML(e.description)}</textarea></label><div class="form-row"><label>Date<input name="date" type="date" required value="${escapeHTML(e.date)}"></label><label>Start time<input name="time" type="time" required value="${escapeHTML(e.time)}"></label></div><label>Venue<input name="venue" required value="${escapeHTML(e.venue)}"></label><label>Category<select name="category">${['Conference','Workshop','Meetup','Networking'].map(c=>`<option ${e.category===c?'selected':''}>${c}</option>`).join('')}</select></label><div class="form-row"><label>Hosts / coordinators<input name="hosts" value="${escapeHTML((e.hosts||[]).map(h=>h.name+'|'+h.role).join(', '))}" placeholder="Name|Host, Name|Coordinator"></label><label>Admins<input name="admins" value="${escapeHTML((e.admins||[]).join(', '))}" placeholder="Admin names, comma separated"></label><label>Help contact<input name="help" type="email" value="${escapeHTML(e.help)}"></label></div><div class="admin-session-editor"><div class="eyebrow">ADD A SCHEDULE SESSION</div><label>Session name<input name="sessionName" placeholder="e.g. Opening keynote"></label><div class="form-row"><label>Session date<input name="sessionDate" type="date" value="${escapeHTML(e.date)}"></label><label>Room<input name="room" placeholder="Room name"></label></div><div class="form-row"><label>Start<input name="start" type="time" value="09:00"></label><label>End<input name="end" type="time" value="10:00"></label></div></div><div class="modal-actions"><button type="button" class="button button-ghost" id="cancelEdit">Cancel</button><button type="submit" class="button button-primary">Save changes →</button></div>`;form.onsubmit=ev=>{ev.preventDefault();const fd=new FormData(form);e.name=fd.get('name').trim();e.description=fd.get('description').trim();e.date=fd.get('date');e.time=fd.get('time');e.venue=fd.get('venue').trim();e.category=fd.get('category');e.help=fd.get('help').trim()||e.help;e.hosts=fd.get('hosts').split(',').map(x=>x.trim()).filter(Boolean).map(x=>{const [name,role='Host']=x.split('|').map(y=>y.trim());return{name,role}});e.admins=fd.get('admins').split(',').map(x=>x.trim()).filter(Boolean);const sn=fd.get('sessionName').trim();if(sn){e.sessions.push({id:'s-'+Date.now(),name:sn,type:'Session',date:fd.get('sessionDate')||e.date,start:fd.get('start'),end:fd.get('end'),room:fd.get('room').trim()||'TBA'});}save();closeModal();form.onsubmit=null;form.dataset.mode='create';form.innerHTML=CREATE_FORM_HTML;renderDetail();showToast('Event details saved.');};modal.classList.remove('hidden');$('cancelEdit').addEventListener('click',()=>{closeModal();form.onsubmit=null;form.dataset.mode='create';form.innerHTML=CREATE_FORM_HTML;});}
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
  const normalRole=role==='Coordinator'?'EVENT COORDINATOR':'EVENT HOST';
  $('personRole').textContent=normalRole;
  $('personName').textContent=name;
  $('personAvatar').textContent=initials(name);
  $('personDescription').textContent=role==='Coordinator'
    ? 'Coordinates the event programme and helps organise the event activities.'
    : 'Welcomes participants and represents the event team during the programme.';
  $('personModal').classList.remove('hidden');
}
function closePersonModal(){$('personModal').classList.add('hidden');}
$('hostList').addEventListener('click',event=>{const button=event.target.closest('[data-person-name]');if(button)openPersonModal(button.dataset.personName,button.dataset.personRole);});
$('coordinatorList').addEventListener('click',event=>{const button=event.target.closest('[data-person-name]');if(button)openPersonModal(button.dataset.personName,button.dataset.personRole);});
$('closePersonModal').addEventListener('click',closePersonModal);
$('personModal').addEventListener('click',event=>{if(event.target===$('personModal'))closePersonModal();});
document.addEventListener('keydown',event=>{if(event.key==='Escape'){closeMobileMenu();closePersonModal();}});

// Local demo account flow for the hackathon prototype.
// Accounts live in this browser and are NOT production authentication.
const AUTH_USERS_KEY='gather_demo_users_v1';
const AUTH_SESSION_KEY='gather_demo_session_v1';
const normalizeEmail=value=>String(value||'').trim().toLowerCase();
// Trim accidental leading/trailing spaces consistently at both sign-up and login.
const normalizePassword=value=>String(value??'').trim();
function getDemoUsers(){
  try{
    const parsed=JSON.parse(localStorage.getItem(AUTH_USERS_KEY)||'[]');
    return Array.isArray(parsed)?parsed.filter(item=>item&&typeof item==='object').map(item=>({...item,email:normalizeEmail(item.email)})):[];
  }catch{return [];}
}
function saveDemoUsers(users){localStorage.setItem(AUTH_USERS_KEY,JSON.stringify(users));}
function setAuthPage(page){
  $('authChoice').classList.toggle('hidden',page!=='choice');
  $('loginPanel').classList.toggle('hidden',page!=='login');
  $('signupPanel').classList.toggle('hidden',page!=='signup');
  $('resetPanel').classList.toggle('hidden',page!=='reset');
  $('authView').classList.remove('hidden');$('homeView').classList.add('hidden');$('detailView').classList.add('hidden');
  window.scrollTo({top:0,behavior:'smooth'});
}
function getDemoSession(){try{return JSON.parse(localStorage.getItem(AUTH_SESSION_KEY)||'null')}catch{return null}}
function syncAccountButtonLabel(){
  const button=$('accountButton');
  if(!button)return;
  const session=getDemoSession();
  button.textContent=session?.name?'Account':'Login';
  button.setAttribute('aria-label',session?.name?'Open account options':'Open Login and Sign up');
}
function showAuth(page='choice'){
  closeMobileMenu();activeEventId=null;setAuthPage(page);syncAccountButtonLabel();
}
$('accountButton').addEventListener('click',()=>showAuth('choice'));
$('authBackHome').addEventListener('click',goHome);
$('goLogin').addEventListener('click',()=>setAuthPage('login'));
$('goSignup').addEventListener('click',()=>setAuthPage('signup'));
$('loginToSignup').addEventListener('click',()=>setAuthPage('signup'));
$('signupToLogin').addEventListener('click',()=>setAuthPage('login'));
$('forgotPasswordBtn').addEventListener('click',()=>{
  const email=normalizeEmail($('loginForm').elements.email.value);
  $('resetForm').elements.email.value=email;
  setAuthPage('reset');
});
$('resetBackToLogin').addEventListener('click',()=>setAuthPage('login'));
$('loginForm').addEventListener('submit',event=>{
  event.preventDefault();
  const data=new FormData(event.currentTarget);
  const email=normalizeEmail(data.get('email'));
  const password=normalizePassword(data.get('password'));
  const user=getDemoUsers().find(item=>normalizeEmail(item.email)===email);
  if(!user){showToast('No local account was found for this email. Please sign up first.');return;}
  if(normalizePassword(user.password)!==password){showToast('This email exists, but the password does not match. Use “Forgot password?” to set a new demo password.');return;}
  localStorage.setItem(AUTH_SESSION_KEY,JSON.stringify({name:user.name,email:user.email}));
  syncAccountButtonLabel();event.currentTarget.reset();goHome();showToast(`Welcome back, ${user.name.split(' ')[0]}!`);
});
$('signupForm').addEventListener('submit',event=>{
  event.preventDefault();
  const data=new FormData(event.currentTarget);
  const name=String(data.get('name')||'').trim();
  const email=normalizeEmail(data.get('email'));
  const password=normalizePassword(data.get('password'));
  const confirm=normalizePassword(data.get('confirmPassword'));
  if(password!==confirm){showToast('Your passwords do not match.');return;}
  if(password.length<6){showToast('Please use a password with at least 6 characters.');return;}
  const users=getDemoUsers();
  if(users.some(item=>normalizeEmail(item.email)===email)){
    $('loginForm').elements.email.value=email;
    setAuthPage('login');
    showToast('This email already has an account. Log in or use Forgot password?');
    return;
  }
  const user={name,email,password};
  users.push(user);saveDemoUsers(users);
  localStorage.setItem(AUTH_SESSION_KEY,JSON.stringify({name,email}));
  syncAccountButtonLabel();event.currentTarget.reset();goHome();showToast('Your Gather account has been created and you are now logged in!');
});
$('resetForm').addEventListener('submit',event=>{
  event.preventDefault();
  const data=new FormData(event.currentTarget);
  const email=normalizeEmail(data.get('email'));
  const password=normalizePassword(data.get('password'));
  const confirm=normalizePassword(data.get('confirmPassword'));
  if(password!==confirm){showToast('Your new passwords do not match.');return;}
  if(password.length<6){showToast('Please use a password with at least 6 characters.');return;}
  const users=getDemoUsers();
  const user=users.find(item=>normalizeEmail(item.email)===email);
  if(!user){showToast('No local account exists for this email. Please sign up first.');return;}
  user.password=password;saveDemoUsers(users);
  localStorage.setItem(AUTH_SESSION_KEY,JSON.stringify({name:user.name,email:user.email}));
  syncAccountButtonLabel();event.currentTarget.reset();goHome();
  showToast('Demo password updated. You are now logged in.');
});

syncAccountButtonLabel();renderHome();setRole('user');
