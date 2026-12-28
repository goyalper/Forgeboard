/* ForgeBoard client: data always comes from the server. Keyboard shortcuts live in shortcuts.js, the profile page in profile.js. */
const API='/api';
const state={me:null,boards:[],boardId:null,boardIds:savedBoards(),columns:[],tasks:[],members:[],tickets:[],view:'overview',boardView:'kanban',stomp:null,subscriptions:new Map(),workspaceSubscription:null,dragged:null,draggedColumn:null,refreshAfterDrag:false,focusTask:null,taskId:null,locks:[],lockRenewal:null,calendarMonth:startOfMonth(),notifications:[]};
const $=s=>document.querySelector(s); const $$=s=>[...document.querySelectorAll(s)];
const escapeHtml=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const icon=n=>`<svg class="i" aria-hidden="true"><use href="#i-${n}"/></svg>`;
const empty=text=>`<div class="empty-state">${text}</div>`;
const titleCase=v=>{const s=String(v||'').replaceAll('_',' ').toLowerCase();return s.charAt(0).toUpperCase()+s.slice(1);};
const priorityTag=p=>`<span class="priority p-${escapeHtml(p)}">${titleCase(escapeHtml(p))}</span>`;
const PRIORITIES=['LOW','MEDIUM','HIGH','URGENT'];
const ROLE_NAMES={OWNER:'Company owner',ADMIN:'Tech admin',MANAGER:'Manager',MEMBER:'Employee'};
const roleName=r=>ROLE_NAMES[r]||titleCase(r);
const canSetUpBoards=()=>state.me?.canSetUpBoards!==false;
const canManageGroups=()=>!!state.me?.canManageGroups;
/** Managers and tech admins create, edit and delete tasks; employees work on them. */
const canEditTasks=()=>!!state.me&&state.me.role!=='MEMBER';
const isAdmin=()=>['OWNER','ADMIN'].includes(state.me?.role);
function startOfMonth(offset=0,from=new Date()){return new Date(from.getFullYear(),from.getMonth()+offset,1);}

async function api(path,method='GET',body){
  const headers={'Accept':'application/json'};
  if(!(body instanceof FormData))headers['Content-Type']='application/json';
  if(method!=='GET')headers[$('meta[name="csrf-header"]').content]=$('meta[name="csrf-token"]').content;
  const res=await fetch(API+path,{method,credentials:'same-origin',headers,body:body===undefined||body instanceof FormData?body:JSON.stringify(body)});
  if(res.status===401){location.href='/login';throw new Error('Please sign in again.');}
  if(res.status===204)return null;
  const data=(res.headers.get('content-type')||'').includes('json')?await res.json():await res.text();
  if(!res.ok)throw new Error(typeof data==='string'?data:(data.message||data.error||'Something went wrong.'));
  return data;
}
/** Runs an action and shows its error, if any, as a message. */
async function attempt(action){try{return await action();}catch(e){toast(e.message,'error');}}
function toast(message,type='success',action){
  const el=document.createElement('div');el.className='toast '+type;el.textContent=message;
  if(action){const b=document.createElement('button');b.type='button';b.textContent=action[0];b.onclick=()=>{el.remove();action[1]();};el.append(b);}
  const stack=$('#toastStack');stack.append(el);
  // Reopening puts the messages above any dialog that is open.
  if(stack.hidePopover){if(stack.matches(':popover-open'))stack.hidePopover();stack.showPopover();}
  setTimeout(()=>el.remove(),action?9000:4200);
}
function initials(name){return (name||'?').trim().split(/\s+/).slice(0,2).map(x=>x[0]).join('').toUpperCase();}
function avatar(name,color,size='',photo=''){return photo?`<span class="avatar ${size}" title="${escapeHtml(name)}"><img src="${escapeHtml(photo)}" alt=""></span>`:name&&name!=='Unassigned'?`<span class="avatar ${size}" style="${/^#[0-9a-f]{6}$/i.test(color||'')?'background:'+color:''}" title="${escapeHtml(name)}">${escapeHtml(initials(name))}</span>`:`<span class="avatar none ${size}" title="Unassigned">–</span>`;}
function friendlyDate(date){return date?new Date(date+'T00:00:00').toLocaleDateString(undefined,{month:'short',day:'numeric'}):'No due date';}
function isoDate(d){return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;}

// ---- Views, dialogs
const VIEWS={overview:loadOverview,board:refreshBoard,calendar:loadCalendar,history:loadHistory,analytics:loadAnalytics,team:loadMembers,company:loadCompany,billing:loadBilling,support:loadTickets,profile:()=>loadProfile(),platform:loadPlatform};
function showView(name){
  if(!$('#view-'+name))return;
  state.view=name;
  $$('.view').forEach(x=>x.classList.toggle('active',x.id==='view-'+name));
  $$('.nav-item').forEach(x=>{const on=x.dataset.view===name;x.classList.toggle('active',on);if(on)x.setAttribute('aria-current','page');else x.removeAttribute('aria-current');});
  closeSidebar();window.scrollTo(0,0);
  return VIEWS[name]();
}
function closeSidebar(){$('#sidebar').classList.remove('open');$('#mobileScrim').classList.remove('show');}
function showModal(title,html){
  $('#modalContent').innerHTML=`<div class="modal-head"><h2 id="modalTitle">${escapeHtml(title)}</h2><button class="icon-btn" type="button" data-close aria-label="Close" title="Close (Esc)">${icon('close')}</button></div><div class="modal-body">${html}</div>`;
  decorateShortcuts($('#modalContent'));
  if(!$('#modal').open)$('#modal').showModal();
  $('#modalContent [autofocus]')?.focus();
}
function closeModal(){releaseTaskLocks();$('#modalContent').innerHTML='';if($('#modal').open)$('#modal').close();}
/** Opens a dialog with one form. The dialog closes when save succeeds. */
function formModal(title,fields,submit,save,left=''){
  showModal(title,`<form class="form" id="modalForm">${fields}<div class="modal-footer">${left}<button type="button" class="btn btn-secondary" data-close>Cancel</button><button class="btn btn-primary" type="submit">${submit}</button></div></form>`);
  onSubmit('#modalForm',async data=>{const after=await save(data);closeModal();if(after)await after();});
}
function onSubmit(selector,handler){
  $(selector).onsubmit=async e=>{
    e.preventDefault();const button=e.target.querySelector('[type=submit]');if(button?.disabled)return;
    if(button)button.disabled=true;
    await attempt(()=>handler(Object.fromEntries(new FormData(e.target)),e.target));
    if(button)button.disabled=false;
  };
}
function confirmAction(message,label='Delete'){
  const box=$('#confirm');$('#confirmText').textContent=message;$('#confirmYes').textContent=label;box.returnValue='no';box.showModal();
  return new Promise(done=>box.addEventListener('close',()=>done(box.returnValue==='yes'),{once:true}));
}
$('#modal').addEventListener('cancel',e=>{e.preventDefault();closeModal();});
$('#modal').addEventListener('close',()=>{if(!$('#modal').open&&$('#modalContent').innerHTML)closeModal();});
$('#modal').addEventListener('click',e=>{if(e.target===$('#modal')||e.target.closest('[data-close]'))closeModal();});

// ---- Start
async function bootstrap(){
  const hour=new Date().getHours();$('#greeting').textContent='Good '+(hour<12?'morning':hour<17?'afternoon':'evening');
  await attempt(async()=>{
    state.me=await api('/me');showIdentity();const hide=(name,on)=>document.body.classList.toggle(name,on);hide('no-board-setup',!canSetUpBoards());hide('no-group-setup',!canManageGroups());hide('no-task-edit',!canEditTasks());
    await Promise.all([loadBoards(),loadMembers()]);
    if(!canEditTasks())$$('[data-cmd="member.new"],#peopleNote').forEach(b=>b.classList.add('hidden'));
    setupRealtime();loadNotifications();
    const params=new URLSearchParams(location.search);history.replaceState(null,'',location.pathname);
    if(params.has('task'))return openTaskAnywhere(Number(params.get('task')));
    if(params.has('google')){showView('profile');return params.get('google')==='connected'?toast('Google connected. You can now sign in with it.'):toast('Choose the Google account that uses '+state.me.email+'. If that account is already connected elsewhere, disconnect it there first.','error');}
    await showView($('#view-'+params.get('view'))?params.get('view'):state.me.platformRole==='PLATFORM_OWNER'?'platform':'overview');
  });
}
function showIdentity(){
  $('#sidebarName').textContent=$('#greetingName').textContent=state.me.name;$('#sidebarEmail').textContent=state.me.email;
  $('#roleName').textContent=state.me.platformRole==='PLATFORM_OWNER'?'Application owner':roleName(state.me.role);
  for(const id of ['#sidebarAvatar','#topAvatar','#profileAvatar']){const el=$(id),photo=state.me.photo;el.innerHTML=photo?`<img src="${escapeHtml(photo)}" alt="">`:escapeHtml(initials(state.me.name));el.style.background=photo?'':state.me.avatarColor||'';}
  $('#companyName').textContent=state.me.workspace.name;
  const logo=$('#companyLogo');logo.classList.toggle('hidden',!state.me.workspace.logo);if(state.me.workspace.logo)logo.src=state.me.workspace.logo;
}
/** Asks for a picture and saves it. */
function choosePicture(path,done){
  const input=document.createElement('input');input.type='file';input.accept='image/png,image/jpeg,image/webp';
  input.onchange=()=>attempt(async()=>{const file=input.files[0];if(!file)return;if(file.size>2*1024*1024)throw new Error('Pictures must be 2 MB or smaller.');const form=new FormData();form.append('file',file);await api(path,'POST',form);await done();});
  input.click();
}
async function openTaskAnywhere(id,boardId){
  if(!boardId)boardId=(await api(`/tasks/${id}`)).boardId;
  await openBoard(boardId);await openTask(id);
}

// ---- Overview
async function loadBoards(){
  state.boards=await api('/boards');
  const exists=id=>state.boards.some(b=>b.id===id);
  state.boardIds=state.boardIds.filter(exists);
  if(!exists(state.boardId))state.boardId=state.boardIds[0]??state.boards[0]?.id??null;
  if(state.boardId!==null&&!state.boardIds.includes(state.boardId))state.boardIds=severalBoards()?[...state.boardIds,state.boardId]:[state.boardId];
  localStorage.setItem('forgeboard-boards',JSON.stringify(severalBoards()?state.boardIds:[]));
  $('#boardSelect').innerHTML=state.boards.map(b=>`<option value="${b.id}">${escapeHtml(b.name)}</option>`).join('');
  $('#boardSelect').value=String(state.boardId??'');
}
/** Tech admins see their company's sign-in links and roles, managers see each person's load. */
function showRolePanel(home){
  const box=$('#rolePanel');box.classList.toggle('hidden',home.mode==='EMPLOYEE');
  if(home.mode==='MANAGER')box.innerHTML=`<div class="panel-heading"><div><h2>Your team</h2><p>Your department, with late work first.</p></div></div><div class="table-scroll"><table class="data-table"><thead><tr><th>Person</th><th>Open</th><th>Late</th><th>Done</th></tr></thead><tbody>${home.team.map(p=>`<tr><td><div class="person-cell">${avatar(p.name,p.avatarColor,'',p.photo)}<span><b>${p.role?escapeHtml(p.name):'General tasks'}</b><small>${p.role?escapeHtml(roleName(p.role)):'Not assigned, so everyone sees them'}</small></span></div></td><td>${p.open}</td><td class="${p.overdue?'overdue':''}">${p.overdue}</td><td>${p.done}</td></tr>`).join('')}</tbody></table></div>`;
  if(home.mode!=='ADMIN')return;
  const link=as=>`${location.origin}/login?as=${as}&company=${home.code}`,n=home.people;
  box.innerHTML=`<div class="panel-heading"><div><h2>Your company's sign-in</h2><p>Company code <b class="company-code">${escapeHtml(home.code)}</b>. Send each person the link for their role.</p></div><div class="heading-actions"><button class="btn btn-quiet" data-cmd="go.company" data-no-hint>Company profile</button><button class="btn btn-quiet" id="changeCode">Change code</button></div></div>
    <div class="role-links">${[['admin','Tech admins',n.OWNER+n.ADMIN],['manager','Managers',n.MANAGER],['employee','Employees',n.MEMBER]].map(([as,label,count])=>`<div><b>${count}</b><span>${label}</span><button class="btn btn-secondary" data-copy-link="${as}">Copy sign-in link</button></div>`).join('')}</div>`;
  $$('[data-copy-link]').forEach(b=>b.onclick=()=>attempt(async()=>{await navigator.clipboard.writeText(link(b.dataset.copyLink));toast('Sign-in link copied.');}));
  $('#changeCode').onclick=()=>formModal('Change company code',`<label>Company code<input name="code" value="${escapeHtml(home.code)}" required minlength="3" maxlength="40" autofocus autocapitalize="none" spellcheck="false"><small>Letters, digits and hyphens. Links with the old code stop working.</small></label>`,'Save code',async f=>{await api('/company','PATCH',f);toast('Company code changed.');return loadOverview;});
}
async function loadOverview(){return attempt(async()=>{
  const home=await api('/dashboard'),own=home.mode==='EMPLOYEE';
  const [a,due]=own?[home.summary,home.tasks]:await Promise.all([api('/analytics'),api('/due')]);
  showRolePanel(home);
  if(own){$('#overviewLead').textContent='Here is the work assigned to you.';$('#dueTitle').textContent='Your open tasks';$('#dueText').textContent='Soonest due date first.';$('#statBoardsLabel').textContent='Still open';}
  $('#statBoards').textContent=own?a.tasks-a.completed:a.boards;$('#statTasks').textContent=a.tasks;$('#statOverdue').textContent=a.overdue;$('#statOverdue').classList.toggle('late',a.overdue>0);
  $('#statCompletion').textContent=a.completionPercent+'%';$('#statCompletedText').textContent=`of tasks finished (${a.completed} of ${a.tasks})`;$('#statProgressBar').style.width=a.completionPercent+'%';
  const today=isoDate(new Date());
  $('#dueList').innerHTML=due.map(t=>`<button class="row" data-row data-open-task="${t.id}" data-board="${t.boardId}"><span class="dot p-${escapeHtml(t.priority)}" title="${titleCase(t.priority)} priority"></span><span class="row-main"><b>${escapeHtml(t.title)}</b><small>${escapeHtml(t.board)}</small></span><span class="row-end ${t.dueDate&&t.dueDate<today?'overdue':''}">${!t.dueDate?'No due date':(t.dueDate<today?'Late, ':'')+(t.dueDate===today?'Today':friendlyDate(t.dueDate))}</span></button>`).join('')||empty(own?'Nothing is assigned to you right now.':'Nothing is due this week.');
  $('#overviewBoardList').innerHTML=state.boards.slice(0,6).map(b=>`<button class="row" data-row data-open-board="${b.id}">${icon('board')}<span class="row-main"><b>${escapeHtml(b.name)}</b>${b.description?`<small>${escapeHtml(b.description)}</small>`:''}</span></button>`).join('')||empty('No boards yet. Create one to get started.');
  const mix=[...PRIORITIES].reverse().map(p=>[p,a.priorities[p]||0]);
  $('#priorityMix').innerHTML=`<div class="mix-bar">${mix.filter(m=>m[1]).map(([p,n])=>`<i class="p-${p}" style="flex:${n}"></i>`).join('')}</div><div class="mix-key">${mix.map(([p,n])=>`<div>${priorityTag(p)}<b>${n}</b></div>`).join('')}</div>`;
});}
document.addEventListener('click',e=>{
  const task=e.target.closest('[data-open-task]'),board=e.target.closest('[data-open-board]');
  if(task)attempt(()=>openTaskAnywhere(Number(task.dataset.openTask),Number(task.dataset.board)));
  if(board)openBoard(Number(board.dataset.openBoard));
});

// ---- Board
// state.boardIds are the boards on screen. state.boardId is the one last used, which board commands apply to.
function savedBoards(){try{const ids=JSON.parse(localStorage.getItem('forgeboard-boards'));return Array.isArray(ids)?ids:[];}catch{return [];}}
const severalBoards=()=>state.boardIds.length>1;
const boardColumns=id=>state.columns.filter(c=>c.boardId===id);
const plural=(n,word)=>`${n} ${word}${n===1?'':'s'}`;
/** Names the board in a dialog title when more than one is on screen. */
const onBoard=(title,id)=>severalBoards()?`${title} in ${state.boards.find(b=>b.id===id)?.name}`:title;
let boardRun=0,boardLoad;
function refreshBoard(){return boardLoad=loadShownBoards(++boardRun);}
async function loadShownBoards(run){return attempt(async()=>{
  await loadBoards();
  const get=what=>Promise.all(state.boardIds.map(id=>api(`/boards/${id}/${what}`)));
  const [columns,tasks]=await Promise.all([get('columns'),get('tasks')]);
  if(run!==boardRun)return boardLoad; // A newer load has started; its data wins.
  state.columns=columns.flat();state.tasks=tasks.flat();
  const several=severalBoards(),board=state.boards.find(b=>b.id===state.boardId);
  $('#boardPick').classList.toggle('hidden',several);$('#boardsShown').classList.toggle('hidden',!several);$('#boardAddGroup').classList.toggle('hidden',several);
  $('#boardsShown').textContent=plural(state.boardIds.length,'board');
  $('#boardDescription').textContent=!several&&board?.description?board.description.replace(/([^.!?])$/,'$1.'):'';
  $('#taskCountLabel').textContent=board?`${plural(state.tasks.length,'task')} in ${plural(state.columns.length,'group')}.`:'';
  renderBoard();subscribeBoards();
});}
async function openBoard(id){state.boardId=id;await showView('board');if(severalBoards())revealBoard(id);}
function setActiveBoard(id){state.boardId=id;$('#boardSelect').value=String(id);$$('[data-board-section]').forEach(s=>s.classList.toggle('active',Number(s.dataset.boardSection)===id));}
function revealBoard(id){setActiveBoard(id);const section=$(`[data-board-section="${id}"]`);section?.scrollIntoView({block:'start'});section?.focus({preventScroll:true});}
// Using anything inside a board makes it the one that board commands apply to.
for(const type of ['pointerdown','focusin','click'])$('#boardRoot').addEventListener(type,e=>{const section=e.target.closest('[data-board-section]');if(section)setActiveBoard(Number(section.dataset.boardSection));},true);
function chooseBoards(){
  if(state.boards.length<2)return toast('Create another board first.','error');
  formModal('Boards to show together',`<div class="board-choices">${state.boards.map(b=>`<label class="check"><input type="checkbox" name="board" value="${b.id}" ${state.boardIds.includes(b.id)?'checked':''}> <span>${escapeHtml(b.name)}</span></label>`).join('')}</div>`,'Show boards',async()=>{
    const ids=$$('#modalForm [name=board]:checked').map(x=>Number(x.value));if(!ids.length)throw new Error('Choose at least one board.');
    showBoards(ids);return()=>showView('board');});
}
function showBoards(ids){state.boardIds=ids;if(!ids.includes(state.boardId))state.boardId=ids[0];}
function filteredTasks(){const q=$('#boardSearch').value.toLowerCase().trim();return state.tasks.filter(t=>!q||`${t.title} ${t.description} ${t.assignee} ${t.priority}`.toLowerCase().includes(q));}
function columnTasks(tasks,id){return tasks.filter(t=>t.columnId===id).sort((a,b)=>(a.position??0)-(b.position??0)||a.id-b.id);}
function renderBoard(){
  const active=document.activeElement,focused=state.focusTask??active?.closest?.('[data-task]')?.dataset.task,focusedMenu=active?.dataset?.columnMenu;state.focusTask=null;
  const tasks=filteredTasks(),root=$('#boardRoot'),several=severalBoards();
  const scroll=new Map([...$$('.column').map(c=>['c'+c.dataset.col,c.querySelector('.task-list').scrollTop]),...$$('[data-track]').map(t=>['t'+t.dataset.track,t.scrollLeft])]);
  root.classList.toggle('several',several);
  root.innerHTML=state.boardIds.map(id=>{
    const board=state.boards.find(b=>b.id===id);if(!board)return '';
    const rows=tasks.filter(t=>t.boardId===id);
    return `<section class="board-section ${id===state.boardId?'active':''}" data-board-section="${id}" tabindex="-1" aria-label="${escapeHtml(board.name)}">${several?boardHead(board,rows.length):''}${state.boardView==='list'?taskTable(rows):kanban(id,rows)}</section>`;
  }).join('')||empty('No boards yet. Create your first board to get started.');
  $$('.column').forEach(c=>{c.querySelector('.task-list').scrollTop=scroll.get('c'+c.dataset.col)||0;});
  $$('[data-track]').forEach(t=>{t.scrollLeft=scroll.get('t'+t.dataset.track)||0;});
  decorateShortcuts(root);bindBoardEvents();
  if(focused)$(`#view-board [data-task="${focused}"]`)?.focus();else if(focusedMenu)$(`[data-column-menu="${focusedMenu}"]`)?.focus();
}
function boardHead(b,count){return `<header class="board-section-head"><h2>${escapeHtml(b.name)}</h2><span class="column-count">${plural(count,'task')}</span><button class="btn btn-quiet" data-cmd="group.new" data-no-hint>${icon('plus')}Add group</button><button class="icon-btn" data-cmd="board.edit" data-no-hint>${icon('edit')}</button><button class="icon-btn" data-cmd="board.delete" data-no-hint>${icon('trash')}</button><button class="icon-btn" data-hide-board="${b.id}" aria-label="Hide ${escapeHtml(b.name)}" title="Hide this board">${icon('close')}</button></header>`;}
function kanban(id,tasks){return `<div class="kanban-board" data-track="${id}">${boardColumns(id).map(col=>{const rows=columnTasks(tasks,col.id);return `<section class="column" data-col="${col.id}" aria-label="${escapeHtml(col.name)}"><div class="column-head" ${canManageGroups()?'draggable="true" title="Drag to reorder group"':''} data-column-drag="${col.id}"><span class="grip">${icon('grip')}</span><strong>${escapeHtml(col.name)}</strong><span class="column-count">${rows.length}</span>${col.finished?`<span class="done-mark" title="Tasks in this group count as done">${icon('check')}</span>`:''}<button class="icon-btn" data-column-menu="${col.id}" aria-label="Edit group ${escapeHtml(col.name)}" title="Edit group (G)">${icon('more')}</button></div><div class="task-list" data-drop="${col.id}">${rows.map(taskCard).join('')||'<div class="column-empty">No tasks here</div>'}</div><button class="column-add" data-add-task="${col.id}">Add a task</button></section>`;}).join('')||empty('This board has no groups yet. Add a group to begin.')}</div>`;}
const memberAvatar=(m,size='')=>avatar(m?.name||'Former member',m?.avatarColor,size,m?.photo);
/** Up to three faces, then a count. A general task shows none. */
function assigneeAvatars(t){
  const ids=t.assigneeIds;if(!ids.length)return `<span class="assignees">${t.general?'<span class="general-tag" title="Not assigned to anyone, so everyone sees it">General</span>':avatar(t.assignee,'','mini')}</span>`;
  return `<span class="assignees" title="${escapeHtml(t.assignee)}">${ids.slice(0,3).map(id=>memberAvatar(state.members.find(m=>m.id===id),'mini')).join('')}${ids.length>3?`<small>+${ids.length-3}</small>`:''}</span>`;
}
/** The server decides which groups count as done: the last one, or one named like Done. */
const isDone=t=>!!state.columns.find(c=>c.id===t.columnId)?.finished;
const doneMark=t=>isDone(t)?`<span class="done-mark" title="Done">${icon('check')}</span>`:'';
const isLate=t=>!isDone(t)&&t.dueDate&&t.dueDate<isoDate(new Date());
const repeats=t=>t.recurrenceType&&t.recurrenceType!=='NONE';
function taskCard(t){return `<article class="task-card ${isDone(t)?'is-done':''}" draggable="true" tabindex="0" role="button" data-task="${t.id}"><b class="task-card-title">${doneMark(t)}${escapeHtml(t.title)}${repeats(t)?` <span title="Repeats">${icon('repeat')}</span>`:''}</b>${t.description?`<p class="task-card-desc">${escapeHtml(t.description)}</p>`:''}<div class="task-card-footer">${priorityTag(t.priority)}${t.dueDate?`<span class="${isLate(t)?'overdue':''}">${friendlyDate(t.dueDate)}</span>`:''}${t.subtaskCount?`<span class="subtask-count ${t.subtasksDone===t.subtaskCount?'done':''}" title="${t.subtasksDone} of ${t.subtaskCount} subtasks done">${icon('check')}${t.subtasksDone}/${t.subtaskCount}</span>`:''}${assigneeAvatars(t)}</div></article>`;}
function taskTable(tasks){return `<div class="panel flush"><table class="data-table"><thead><tr><th>Task</th><th>Group</th><th>Priority</th><th>Assigned to</th><th>Due date</th></tr></thead><tbody>${tasks.map(t=>`<tr data-task="${t.id}" data-row tabindex="0"><td>${doneMark(t)}<b>${escapeHtml(t.title)}</b></td><td>${escapeHtml(state.columns.find(c=>c.id===t.columnId)?.name||'–')}</td><td>${priorityTag(t.priority)}</td><td>${t.general?'General':escapeHtml(t.assignee)}</td><td class="${isLate(t)?'overdue':''}">${friendlyDate(t.dueDate)}</td></tr>`).join('')||'<tr><td colspan="5" class="table-empty">No matching tasks.</td></tr>'}</tbody></table></div>`;}
const placeOf=t=>({columnId:t.columnId,position:columnTasks(state.tasks,t.columnId).findIndex(x=>x.id===t.id)});
async function moveTask(id,columnId,position){return attempt(async()=>{const task=()=>state.tasks.find(t=>t.id===id),before=task(),from=before&&placeOf(before),wasDone=before&&isDone(before);await api(`/tasks/${id}/move`,'POST',{columnId,position});await refreshBoard();if(from&&task()){const to=placeOf(task());if(from.columnId!==to.columnId||from.position!==to.position)remember({kind:'move',id,title:before.title,before:from,after:to});}if(!wasDone&&task()&&isDone(task()))toast(`“${task().title}” is done.`);});}
/** Moves a group so that it ends up at index "to" on its own board. */
async function moveColumn(id,to){
  const boardId=state.columns.find(c=>c.id===id)?.boardId,order=boardColumns(boardId).map(c=>c.id),from=order.indexOf(id);
  if(from<0||to<0||to>=order.length||from===to)return;
  order.splice(to,0,order.splice(from,1)[0]);
  await attempt(()=>api(`/boards/${boardId}/columns/order`,'PUT',{columnIds:order}));
  await refreshBoard();
}
function endDrag(){state.dragged=state.draggedColumn=null;if(state.refreshAfterDrag){state.refreshAfterDrag=false;liveRefresh();}}
function bindBoardEvents(){
  const clear=card=>card.classList.remove('drop-before','drop-after');
  const lowerHalf=(e,card)=>{const r=card.getBoundingClientRect();return e.clientY>=r.top+r.height/2;};
  const boardOf=(rows,id)=>rows.find(x=>x.id===id)?.boardId;
  // A task can only move between the groups of its own board.
  const accepts=list=>state.dragged&&boardOf(state.tasks,state.dragged)===boardOf(state.columns,Number(list.dataset.drop));
  $$('#boardRoot tr[data-task]').forEach(row=>row.onclick=()=>openTask(Number(row.dataset.task)));
  $$('.task-card').forEach(card=>{
    const id=Number(card.dataset.task),list=card.closest('[data-drop]');
    card.onclick=()=>openTask(id);
    card.ondragstart=e=>{state.dragged=id;state.draggedColumn=null;card.classList.add('dragging');e.dataTransfer.effectAllowed='move';e.dataTransfer.setData('text/plain',String(id));};
    card.ondragend=()=>{card.classList.remove('dragging');$$('.task-card').forEach(clear);endDrag();};
    card.ondragover=e=>{if(!accepts(list)||state.dragged===id)return;e.preventDefault();const after=lowerHalf(e,card);card.classList.toggle('drop-after',after);card.classList.toggle('drop-before',!after);};
    card.ondragleave=()=>clear(card);
    card.ondrop=e=>{if(!accepts(list))return;e.preventDefault();e.stopPropagation();if(state.dragged===id)return;
      const others=[...list.querySelectorAll('[data-task]')].filter(x=>Number(x.dataset.task)!==state.dragged);
      moveTask(state.dragged,Number(list.dataset.drop),others.indexOf(card)+(lowerHalf(e,card)?1:0));};
  });
  $$('[data-drop]').forEach(list=>{
    list.ondragenter=list.ondragover=e=>{if(!accepts(list))return;e.preventDefault();list.classList.add('drop-active');};
    list.ondragleave=e=>{if(!list.contains(e.relatedTarget))list.classList.remove('drop-active');};
    list.ondrop=e=>{list.classList.remove('drop-active');if(!accepts(list))return;e.preventDefault();moveTask(state.dragged,Number(list.dataset.drop),list.querySelectorAll('[data-task]').length);};
  });
  $$('[data-add-task]').forEach(b=>b.onclick=()=>openTaskForm(Number(b.dataset.addTask)));
  $$('[data-column-menu]').forEach(b=>b.onclick=()=>openColumnMenu(Number(b.dataset.columnMenu)));
  $$('[data-hide-board]').forEach(b=>b.onclick=()=>{showBoards(state.boardIds.filter(id=>id!==Number(b.dataset.hideBoard)));refreshBoard();});
  const clearColumns=()=>$$('.column').forEach(c=>c.classList.remove('column-before','column-after'));
  $$('[data-column-drag]').forEach(head=>{
    const column=head.closest('.column');
    head.ondragstart=e=>{state.draggedColumn=Number(head.dataset.columnDrag);state.dragged=null;const r=column.getBoundingClientRect();e.dataTransfer.setData('text/plain',head.dataset.columnDrag);e.dataTransfer.effectAllowed='move';e.dataTransfer.setDragImage(column,e.clientX-r.left,e.clientY-r.top);setTimeout(()=>column.classList.add('dragging'));};
    head.ondragend=()=>{column.classList.remove('dragging');clearColumns();endDrag();};
  });
  // The whole track takes a dragged group, so it can be dropped anywhere along the row, gaps and cards included.
  $$('[data-track]').forEach(track=>{
    const accepted=()=>state.draggedColumn&&boardOf(state.columns,state.draggedColumn)===Number(track.dataset.track);
    const others=()=>[...track.querySelectorAll('.column')].filter(c=>Number(c.dataset.col)!==state.draggedColumn);
    const indexAt=(e,columns)=>{const at=columns.findIndex(c=>{const r=c.getBoundingClientRect();return e.clientX<r.left+r.width/2;});return at<0?columns.length:at;};
    // A quick flick can end on dragenter without a dragover, so both must accept the drop.
    for(const type of ['dragenter','dragover'])track.addEventListener(type,e=>{if(!accepted())return;e.preventDefault();clearColumns();const columns=others(),at=indexAt(e,columns);if(at<columns.length)columns[at].classList.add('column-before');else columns.at(-1)?.classList.add('column-after');});
    track.addEventListener('dragleave',e=>{if(!track.contains(e.relatedTarget))clearColumns();});
    track.addEventListener('drop',e=>{if(!accepted())return;e.preventDefault();moveColumn(state.draggedColumn,indexAt(e,others()));});
  });
}
const defaultSubtaskField=(items=[])=>`<label>Default subtasks<textarea name="defaultSubtasks" placeholder="e.g. Check spelling">${escapeHtml(items.join('\n'))}</textarea><small>One per line. They are added to each task that enters this group, and can then be changed on the task.</small></label>`;
const groupBody=f=>({name:f.name,defaultSubtasks:f.defaultSubtasks.split('\n')});
function openColumnMenu(id){
  const col=state.columns.find(c=>c.id===id);if(!col)return;
  const columns=boardColumns(col.boardId),at=columns.indexOf(col);
  const position=`<label>Position<select name="position">${columns.map((c,i)=>option(i,i===at?`${i+1} (now)`:`${i+1}, ${i<at?'before':'after'} ${c.name}`,i===at)).join('')}</select></label>`;
  formModal('Edit group',`<label>Group name<input name="name" value="${escapeHtml(col.name)}" required autofocus></label>${defaultSubtaskField(col.defaultSubtasks)}${position}`,'Save group',async f=>{await api(`/columns/${id}`,'PATCH',groupBody(f));toast('Group updated.');const to=Number(f.position);return to===at?refreshBoard:()=>moveColumn(id,to);},'<button type="button" class="btn btn-danger left" data-cmd="dialog.delete" id="deleteColumn">Delete group</button>');
  $('#deleteColumn').onclick=()=>attempt(async()=>{if(!await confirmAction(`Delete the group “${col.name}”? It must be empty.`))return;await api(`/columns/${id}`,'DELETE');closeModal();await refreshBoard();toast('Group deleted.');});
}
function openGroupForm(){const boardId=state.boardId;if(!boardId)return toast('Create a board first.','error');formModal(onBoard('Add a group',boardId),'<label>Group name<input name="name" required autofocus placeholder="e.g. Waiting on client"></label>'+defaultSubtaskField()+'<p class="fine-print">New groups go last, and tasks in the last group count as done. Drag the group to move it.</p>','Add group',async f=>{await api(`/boards/${boardId}/columns`,'POST',groupBody(f));toast('Group added.');return refreshBoard;});}
const boardFields=(b={})=>`<label>Board name<input name="name" value="${escapeHtml(b.name||'')}" placeholder="e.g. Website redesign" required maxlength="100" autofocus></label><label>Description<textarea name="description" placeholder="What is this board for?">${escapeHtml(b.description||'')}</textarea></label>`;
function openBoardForm(){formModal('New board',boardFields(),'Create board',async f=>{const {id}=await api('/boards','POST',f);toast('Board created.');return()=>openBoard(id);});}
function editBoard(){const b=state.boards.find(x=>x.id===state.boardId);if(b)formModal('Edit board',boardFields(b),'Save board',async f=>{await api(`/boards/${b.id}`,'PATCH',f);toast('Board updated.');return refreshBoard;});}
async function deleteBoard(){const b=state.boards.find(x=>x.id===state.boardId);if(!b||!await confirmAction(`Permanently delete “${b.name}” with all its tasks, comments and files?`))return;await attempt(async()=>{await api(`/boards/${b.id}`,'DELETE');state.boardId=null;await refreshBoard();toast('Board deleted.');});}
$('#boardSelect').onchange=e=>{state.boardId=Number(e.target.value);refreshBoard();};
$('#boardSearch').oninput=renderBoard;
function setBoardView(view){state.boardView=view;$$('[data-board-view]').forEach(x=>{x.classList.toggle('selected',x.dataset.boardView===view);x.setAttribute('aria-pressed',x.dataset.boardView===view);});renderBoard();}
$$('[data-board-view]').forEach(b=>b.onclick=()=>setBoardView(b.dataset.boardView));

// ---- Tasks
const option=(value,label,chosen)=>`<option value="${escapeHtml(value)}" ${chosen?'selected':''}>${escapeHtml(label)}</option>`;
function taskFields(t,locked=''){
  return `<label>Task name<input name="title" value="${escapeHtml(t.title||'')}" placeholder="What needs to get done?" required maxlength="240" ${locked||'autofocus'}></label>
  <label>Description<textarea name="description" placeholder="Details, context or acceptance criteria" ${locked}>${escapeHtml(t.description||'')}</textarea></label>
  <div class="form-two"><label>Group<select name="columnId">${boardColumns(t.boardId).map(c=>option(c.id,c.name,t.columnId===c.id)).join('')}</select></label><label>Priority<select name="priority">${PRIORITIES.map(p=>option(p,titleCase(p),(t.priority||'MEDIUM')===p)).join('')}</select></label></div>
  ${assigneeField(t.assigneeIds||[])}
  <div class="form-two"><label>Due date<input type="date" name="dueDate" value="${t.dueDate||''}"></label></div>
  <details class="repeat-box" ${repeats(t)?'open':''}><summary>Repeat and reminder</summary>
    <div class="form-two"><label>Repeat<select name="recurrenceType">${[['NONE','Does not repeat'],['DAILY','Daily'],['WEEKLY','Weekly'],['MONTHLY','Monthly'],['YEARLY','Yearly']].map(([v,l])=>option(v,l,(t.recurrenceType||'NONE')===v)).join('')}</select></label><label>Every<input type="number" name="recurrenceInterval" min="1" max="365" value="${t.recurrenceInterval||1}"></label></div>
    <div class="form-two"><label>Repeat until<input type="date" name="recurrenceEndDate" value="${t.recurrenceEndDate||''}"></label></div>
    <label class="check"><input type="checkbox" name="reminderEnabled" ${t.reminderEnabled!==false?'checked':''}> Remind the people assigned one day before</label>
    <p class="fine-print">The next task is created when this one is done, which means it reaches the last group of the board, or one named Done, Completed or Closed.</p></details>`;
}
/** People this person can't assign stay on the task and are shown without a choice. */
function assigneeField(ids){
  const people=[...state.members.filter(m=>m.canAssign||ids.includes(m.id)),...ids.filter(id=>!state.members.some(m=>m.id===id)).map(id=>({id,name:'Former member',canAssign:true}))];
  return `<fieldset class="assignee-pick"><legend>Assigned to</legend><div>${people.map(m=>`<label><input type="checkbox" name="assigneeIds" value="${m.id}" ${ids.includes(m.id)?'checked':''} ${m.canAssign?'':'disabled'}>${memberAvatar(m,'mini')}<span>${escapeHtml(m.name)}${m.id===state.me.id?' (you)':''}</span></label>`).join('')}</div><small>Choose everyone who works on it. Only they, their manager and tech admins see it. With nobody chosen it is a general task for everyone.</small></fieldset>`;
}
const taskBody=f=>({...f,assigneeIds:$$('#modal [name=assigneeIds]:checked').map(x=>Number(x.value)),columnId:Number(f.columnId),recurrenceInterval:Number(f.recurrenceInterval||1),reminderEnabled:f.reminderEnabled==='on'});
function openTaskForm(columnId){const {boardId}=state.columns.find(c=>c.id===columnId);formModal(onBoard('New task',boardId),taskFields({columnId,boardId}),'Create task',async f=>{const t=await api(`/boards/${boardId}/tasks`,'POST',taskBody(f));state.focusTask=t.id;remember({kind:'create',id:t.id,title:t.title});toast('Task created.');return()=>showView('board');});}
async function newTask(){
  if(!state.boardId)return toast('Create a board first.','error');
  const column=Number(document.activeElement?.closest?.('.column')?.dataset.col)||undefined;
  if(state.view!=='board'||!boardColumns(state.boardId).length)await showView('board');
  const columns=boardColumns(state.boardId);
  if(!columns.length)return toast('Add a group to this board first.','error');
  openTaskForm(column??columns[0].id);
}
async function deleteTask(id,title){if(!canEditTasks())return;if(!await confirmAction(`Delete “${title}”? You can undo this until you close or reload the page.`))return;await attempt(async()=>{await api(`/tasks/${id}`,'DELETE');if($('#modal').open)closeModal();remember({kind:'delete',id,title});await refreshBoard();toast('Task deleted.','success',['Undo',undo]);});}
/** What an employee sees instead of the edit form: the details, and the one thing they can change. */
function taskFacts(t){
  const facts=[['Assigned to',t.general?'Everyone (general task)':t.assignee],['Priority',titleCase(t.priority)],['Due date',friendlyDate(t.dueDate)],...(repeats(t)?[['Repeats',titleCase(t.recurrenceType)]]:[])];
  return `${t.description?`<p class="task-text">${escapeHtml(t.description)}</p>`:''}<dl class="facts">${facts.map(([k,v])=>`<div><dt>${k}</dt><dd>${escapeHtml(v)}</dd></div>`).join('')}</dl><label>Group<select name="columnId">${boardColumns(t.boardId).map(c=>option(c.id,c.name,t.columnId===c.id)).join('')}</select></label>`;
}
async function openTask(id){return attempt(async()=>{
  releaseTaskLocks();
  const task=await api(`/tasks/${id}`);state.taskId=id;let locked='';
  if(canEditTasks())for(const field of ['title','description']){try{await api(`/tasks/${id}/locks`,'POST',{field});state.locks.push(field);}catch{locked='disabled';}}
  showModal(task.title,`${locked?'<div class="alert info">Someone else is editing this task, so its name and description are read-only for now.</div>':''}
  <form id="detailForm" class="form">${canEditTasks()?taskFields(task,locked):taskFacts(task)}<div class="modal-footer">${canEditTasks()?'<button type="button" class="btn btn-danger left" data-cmd="dialog.delete" id="deleteTask">Delete task</button>':''}<button type="button" class="btn btn-secondary" data-close>Close</button><button class="btn btn-primary" type="submit">Save task</button></div></form>
  <div class="detail-section"><h3>Subtasks</h3><div id="checklistRows"></div><form id="checklistForm" class="inline-add"><input name="text" placeholder="Add a subtask" aria-label="New subtask" required maxlength="255"><button class="btn btn-secondary" type="submit">Add</button></form></div>
  <div class="detail-section"><h3>Comments</h3><div id="commentRows"></div><form id="commentForm" class="inline-add"><input name="message" placeholder="Write a comment" aria-label="New comment" required maxlength="4000"><button class="btn btn-secondary" type="submit">Send</button></form></div>
  <div class="detail-section"><h3>Files</h3><div id="fileRows"></div><form id="taskFileForm" class="inline-add"><input type="file" name="file" aria-label="File to attach" required><button class="btn btn-secondary" type="submit">Upload</button></form><p class="fine-print">Up to 20 MB each. Only people who see this task can open them.</p></div>
  <div class="detail-section"><h3>History</h3><div id="taskHistory"></div></div>`);
  if(canEditTasks())$('#deleteTask').onclick=()=>deleteTask(id,task.title);
  onSubmit('#detailForm',async f=>{const body=canEditTasks()?{...taskBody(f),version:task.version}:{columnId:Number(f.columnId),version:task.version};if(locked){delete body.title;delete body.description;}rememberEdit(task,await api(`/tasks/${id}`,'PATCH',body));state.focusTask=id;closeModal();await refreshBoard();toast('Task saved.');});
  onSubmit('#checklistForm',async(f,form)=>{await api(`/tasks/${id}/checklist`,'POST',f);form.reset();await loadTaskActivity(id);});
  onSubmit('#commentForm',async(f,form)=>{await api(`/tasks/${id}/comments`,'POST',f);form.reset();await loadTaskActivity(id);});
  onSubmit('#taskFileForm',async(f,form)=>{await api(`/tasks/${id}/attachments`,'POST',new FormData(form));form.reset();await loadTaskActivity(id);toast('File uploaded.');});
  state.lockRenewal=setInterval(async()=>{for(const field of state.locks){try{await api(`/tasks/${id}/locks`,'POST',{field});}catch{toast('Your edit lock expired or was taken by someone else.','error');}}},25000);
  await loadTaskActivity(id);
});}
/** Reloads everything below the task form, so unsaved edits in the form are kept. */
async function loadTaskActivity(id){
  const [items,comments,files,lifecycle]=await Promise.all(['checklist','comments','attachments','history'].map(p=>api(`/tasks/${id}/${p}`)));
  if(state.taskId!==id||!$('#checklistRows'))return;
  $('#checklistRows').innerHTML=items.map(i=>`<div class="checklist-row ${i.completed?'done':''}" data-subtask="${i.id}"><input type="checkbox" aria-label="Done: ${escapeHtml(i.text)}" ${i.completed?'checked':''}><textarea rows="1" maxlength="255" aria-label="Subtask" title="Edit subtask">${escapeHtml(i.text)}</textarea><button type="button" class="icon-btn" aria-label="Remove subtask ${escapeHtml(i.text)}" title="Remove subtask">${icon('trash')}</button></div>`).join('');
  $$('[data-subtask]').forEach(bindSubtask);
  $('#commentRows').innerHTML=comments.map(c=>`<div class="comment-row"><b>${escapeHtml(c.authorName)}</b><small>${new Date(c.createdAt).toLocaleString()}</small><p>${escapeHtml(c.message)}</p></div>`).join('');
  $('#fileRows').innerHTML=files.map(f=>`<a class="attachment-link" href="/api/files/task/${f.id}">${icon('download')}${escapeHtml(f.originalName)} (${(f.size/1048576).toFixed(1)} MB)</a>`).join('');
  $('#taskHistory').innerHTML=renderLifecycle(lifecycle);decorateShortcuts($('#taskHistory'));
}
/** Ticking, renaming and removing leave the other rows alone, so nothing being typed is lost. */
function bindSubtask(row){
  const path='/checklist/'+row.dataset.subtask,box=row.querySelector('input'),text=row.querySelector('textarea');let saved=text.value;
  box.onchange=()=>attempt(async()=>{const wanted=box.checked;box.checked=!wanted;await api(path,'PATCH',{completed:wanted});box.checked=wanted;row.classList.toggle('done',wanted);});
  text.onkeydown=e=>{if(e.key==='Enter'){e.preventDefault();e.stopPropagation();text.blur();}};
  text.onchange=async()=>{const item=await attempt(()=>api(path,'PATCH',{text:text.value.replace(/\s+/g,' ')}));if(item)saved=item.text;text.value=saved;};
  row.querySelector('button').onclick=()=>attempt(async()=>{await api(path,'DELETE');row.remove();$('#checklistForm input')?.focus();});
}
function releaseTaskLocks(){
  clearInterval(state.lockRenewal);state.lockRenewal=null;
  const id=state.taskId;if(id)state.locks.forEach(field=>api(`/tasks/${id}/locks/${field}`,'DELETE').catch(()=>{}));
  state.locks=[];state.taskId=null;
}

// ---- Undo and redo
// Steps cover this person's own task changes since the page was opened. The server checks their rights again each time.
const undoSteps=[],redoSteps=[],EDIT_FIELDS=['title','description','priority','assigneeIds','dueDate','columnId','recurrenceType','recurrenceInterval','recurrenceEndDate','reminderEnabled'];
let undoing=false;
const fieldsOf=t=>Object.fromEntries(EDIT_FIELDS.map(k=>[k,k==='assigneeIds'?[...t[k]].sort((a,b)=>a-b):t[k]??'']));
const same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
function remember(step){undoSteps.push(step);if(undoSteps.length>50)undoSteps.shift();redoSteps.length=0;showUndo();}
function rememberEdit(was,now){
  const before=fieldsOf(was),after=fieldsOf(now);for(const k of EDIT_FIELDS)if(same(before[k],after[k])){delete before[k];delete after[k];}
  if(Object.keys(after).length)remember({kind:'edit',id:now.id,title:now.title,before,after});
}
function showUndo(){$('#undoButton').disabled=!undoSteps.length;$('#redoButton').disabled=!redoSteps.length;}
const STEP_NAMES={create:'creating',delete:'deleting',move:'moving',edit:'editing'};
/** Takes a task from one recorded state to the other, unless somebody has changed the same thing since. */
async function replay({kind,id},from,to,back){
  if(kind==='create'||kind==='delete')return (kind==='create')===back?api(`/tasks/${id}`,'DELETE'):api(`/tasks/${id}/restore`,'POST',{});
  const task=await api(`/tasks/${id}`),now=kind==='move'?{columnId:task.columnId}:fieldsOf(task);
  if(Object.keys(now).some(k=>k in from&&!same(now[k],from[k])))throw new Error('This task has been changed since, so it was left as it is.');
  return kind==='move'?api(`/tasks/${id}/move`,'POST',to):api(`/tasks/${id}`,'PATCH',{...to,version:task.version});
}
async function travel(steps,other,back){
  if(undoing)return;const step=steps.pop();if(!step)return toast(back?'Nothing to undo.':'Nothing to redo.','error');
  undoing=true;
  try{
    const [from,to]=back?[step.after,step.before]:[step.before,step.after];
    await replay(step,from,to,back);other.push(step);state.focusTask=step.id;
    toast(`${back?'Undid':'Redid'} ${STEP_NAMES[step.kind]} “${step.title}”.`);
  }catch(e){if(e instanceof TypeError)steps.push(step);toast(e.message,'error');}
  finally{undoing=false;showUndo();}
  await VIEWS[state.view]();
}
const undo=()=>travel(undoSteps,redoSteps,true),redo=()=>travel(redoSteps,undoSteps,false);

// ---- Calendar
async function loadCalendar(){return attempt(async()=>{
  const month=state.calendarMonth,start=new Date(month);start.setDate(1-month.getDay());
  const day=i=>new Date(start.getFullYear(),start.getMonth(),start.getDate()+i);
  const items=await api(`/calendar?from=${isoDate(start)}&to=${isoDate(day(41))}`);
  $('#calendarMonthTitle').textContent=month.toLocaleDateString(undefined,{month:'long',year:'numeric'});
  const groups=Map.groupBy?Map.groupBy(items,t=>t.dueDate):items.reduce((m,t)=>m.set(t.dueDate,[...(m.get(t.dueDate)||[]),t]),new Map());
  $('#calendarGrid').innerHTML=Array.from({length:42},(_,i)=>{const d=day(i),key=isoDate(d),rows=groups.get(key)||[];return `<div class="calendar-day ${d.getMonth()!==month.getMonth()?'outside-month':''} ${key===isoDate(new Date())?'is-today':''}"><div class="calendar-day-head">${d.getDate()}</div>${rows.slice(0,3).map(t=>`<button class="calendar-event" data-row data-open-task="${t.id}" data-board="${t.boardId}" title="${escapeHtml(t.title)}, ${titleCase(t.priority)} priority"><i class="dot p-${escapeHtml(t.priority)}"></i><span>${escapeHtml(t.title)}</span></button>`).join('')}${rows.length>3?`<span class="calendar-more">${rows.length-3} more</span>`:''}</div>`;}).join('');
});}
function moveCalendar(months){state.calendarMonth=months===0?startOfMonth():startOfMonth(months,state.calendarMonth);return loadCalendar();}

// ---- Activity
function updateLogDownloads(){const board=$('#historyBoard').value;['task','column'].forEach(by=>{$(`#download-${by}-logs`).href=`/api/history/export?by=${by}${board?'&boardId='+board:''}`;});}
$('#historyBoard').onchange=()=>loadHistory();
const historyIcon=action=>icon({TASK_CREATED:'plus',TASK_UPDATED:'edit',TASK_MOVED:'move',TASK_REORDERED:'move',TASK_DELETED:'trash',TASK_RESTORED:'undo',BOARD_DELETED:'trash',COLUMN_DELETED:'trash',COMMENT_ADDED:'comment',RECURRING_TASK_CREATED:'repeat',ATTACHMENT_ADDED:'download'}[action]||(action.startsWith('CHECKLIST')?'check':'board'));
const historyItem=(e,extra='')=>`<article class="history-item" ${extra?'data-row tabindex="0"':''}>${historyIcon(e.action)}<div class="history-copy"><b>${escapeHtml(e.actorName)}</b> ${escapeHtml(e.description)}${renderChanges(e.changes)}<div><small>${new Date(e.createdAt).toLocaleString()}</small></div></div>${extra}</article>`;
async function loadHistory(){return attempt(async()=>{
  const picker=$('#historyBoard'),chosen=picker.value;picker.innerHTML='<option value="">All boards</option>'+state.boards.map(b=>option(b.id,b.name,String(b.id)===chosen)).join('');updateLogDownloads();
  const board=picker.value,items=await api('/history'+(board?'?boardId='+board:''));
  if(picker.value!==board)return; // Another board was chosen while this one loaded.
  $('#historyTimeline').innerHTML=items.map(e=>historyItem(e,e.taskId?`<button class="text-link" data-primary data-task-history="${e.taskId}">Task history</button>`:'')).join('')||empty(board?'No activity on this board yet.':'No activity yet. Changes to tasks and comments will appear here.');
  $$('[data-task-history]').forEach(b=>b.onclick=()=>attempt(async()=>{const l=await api(`/tasks/${b.dataset.taskHistory}/history`);showModal(l.title||'Deleted task',renderLifecycle(l));
    if(l.deleted&&canEditTasks()){$('#modal .modal-footer').insertAdjacentHTML('afterbegin','<button type="button" class="btn btn-primary" id="restoreTask">Restore task</button>');$('#restoreTask').onclick=()=>attempt(async()=>{const t=await api(`/tasks/${l.taskId}/restore`,'POST',{});closeModal();toast('Task restored.');await openTaskAnywhere(t.id,t.boardId);});}}));
});}
function formatDuration(seconds){const m=Math.floor(seconds/60),h=Math.floor(m/60),d=Math.floor(h/24);if(d)return d+'d'+(h%24?` ${h%24}h`:'');if(h)return h+'h'+(m%60?` ${m%60}m`:'');return m?m+'m':'under 1m';}
function renderChanges(changes){return (changes||[]).length?`<ul class="change-list">${changes.map(c=>`<li><b>${escapeHtml(c.field)}:</b> ${c.oldValue?`<del>${escapeHtml(c.oldValue)}</del> to `:''}${c.newValue?`<ins>${escapeHtml(c.newValue)}</ins>`:'nothing'}</li>`).join('')}</ul>`:'';}
function renderLifecycle(l){
  const facts=[l.createdAt&&'Created '+new Date(l.createdAt).toLocaleString()+'.',l.completedAt&&'Completed '+new Date(l.completedAt).toLocaleString()+'.',l.deleted&&'This task has been deleted.'].filter(Boolean).join(' ');
  return `<p class="fine-print">${escapeHtml(facts)}</p><div class="stage-track">${l.stages.map(s=>`<div class="stage-chip ${s.leftAt?'':'current'}"><b>${escapeHtml(s.group||'No group')}</b><small>${formatDuration(s.seconds)}${s.leftAt?'':' so far'}</small></div>`).join('')}</div>${l.stagesComplete?'':'<p class="fine-print">Time in each group is only known from when detailed history was added.</p>'}${[...l.events].reverse().map(e=>historyItem(e)).join('')||empty('No activity recorded for this task yet.')}<div class="modal-footer"><a class="btn btn-secondary" data-cmd="dialog.log" href="/api/tasks/${l.taskId}/history/export" download>${icon('download')}Download log (CSV)</a></div>`;
}

// ---- Notifications
async function loadNotifications(){
  try{const r=await api('/notifications');state.notifications=r.items;const badge=$('#notificationCount');badge.textContent=r.unread>9?'9+':r.unread;badge.classList.toggle('hidden',!r.unread);}
  catch(e){console.warn('Notifications unavailable',e);}
}
async function openNotifications(){
  await loadNotifications();
  showModal('Notifications',`<div class="row-list">${state.notifications.map(n=>`<article class="row ${n.read?'':'unread'}" data-row tabindex="0"><div class="row-main"><b>${escapeHtml(n.title)}</b><p>${escapeHtml(n.message)}</p><small>${new Date(n.createdAt).toLocaleString()}</small></div>${n.taskId&&n.type!=='TASK_DELETED'?`<button class="text-link" data-primary data-notification-task="${n.taskId}" data-id="${n.id}">Open task</button>`:''}${n.read?'':`<button class="text-link" data-read="${n.id}" data-danger>Mark read</button>`}</article>`).join('')||empty('You’re all caught up.')}</div><div class="modal-footer"><button class="btn btn-secondary" data-cmd="dialog.readAll">Mark all read</button></div>`);
  const read=id=>api(`/notifications/${id}/read`,'PATCH',{});
  $$('[data-read]').forEach(b=>b.onclick=()=>attempt(async()=>{await read(b.dataset.read);await openNotifications();}));
  $$('[data-notification-task]').forEach(b=>b.onclick=()=>attempt(async()=>{await read(b.dataset.id);closeModal();loadNotifications();await openTaskAnywhere(Number(b.dataset.notificationTask));}));
}
async function readAllNotifications(){return attempt(async()=>{await api('/notifications/read-all','POST',{});await openNotifications();});}
setInterval(loadNotifications,60000);

// ---- Analytics, people
async function loadAnalytics(){return attempt(async()=>{const d=await api('/analytics');$('#analyticsTasks').textContent=d.tasks;$('#analyticsDone').textContent=d.completed;$('#analyticsOverdue').textContent=d.overdue;$('#analyticsRate').textContent=d.completionPercent+'%';renderBars('#priorityBars',Object.entries(d.priorities).map(([k,v])=>[titleCase(k),v]));renderBars('#workloadBars',Object.entries(d.workload).sort((a,b)=>b[1]-a[1]));});}
function renderBars(selector,rows){const max=Math.max(1,...rows.map(r=>r[1]));$(selector).innerHTML=rows.map(([k,v])=>`<div class="bar-row"><span class="bar-label" title="${escapeHtml(k)}">${escapeHtml(k)}</span><div class="bar-track"><div class="bar-fill" style="width:${v/max*100}%"></div></div><span class="bar-value">${v}</span></div>`).join('')||empty('No tasks yet.');}
async function loadMembers(){return attempt(async()=>{
  state.members=await api('/members');$('#memberCount').textContent=state.members.length+(state.members.length===1?' person':' people');
  $('#memberRows').innerHTML=state.members.map(m=>`<tr data-row tabindex="0"><td><div class="person-cell">${memberAvatar(m)}<span><b>${escapeHtml(m.name)}</b><small>${escapeHtml([m.jobTitle,m.email].filter(Boolean).join(', '))}</small></span></div></td><td><span class="chip">${escapeHtml(roleName(m.role))}</span>${m.manageGroups?' <span class="chip good">Can change groups</span>':''}</td><td>${escapeHtml(m.department)||(m.role==='MEMBER'?'No department':'–')}</td><td>${new Date(m.joinedAt).toLocaleDateString()}</td><td>${m.canManage?`<button class="text-link" data-primary data-edit-member="${m.id}">Edit</button>${m.id===state.me.id?'':` <button class="text-link danger" data-danger data-remove-member="${m.id}">Remove</button>`}`:''}</td></tr>`).join('');
  const member=id=>state.members.find(m=>m.id===Number(id));
  $$('[data-edit-member]').forEach(b=>b.onclick=()=>{const m=member(b.dataset.editMember);
    formModal(`Edit ${m.name}`,`<div class="form-two"><label>Full name<input name="name" value="${escapeHtml(m.name)}" required minlength="2" maxlength="120" autofocus></label><label>Job title<input name="jobTitle" value="${escapeHtml(m.jobTitle)}" maxlength="120"></label></div><div class="form-two"><label>Phone<input name="phone" type="tel" value="${escapeHtml(m.phone)}" maxlength="40"></label><label>Location<input name="location" value="${escapeHtml(m.location)}" maxlength="120"></label></div>${placeFields(m)}`,'Save person',async f=>{await api(`/members/${m.id}`,'PATCH',personBody(f));toast('Person saved.');if(m.id===state.me.id)return()=>location.reload();return loadMembers;});bindPlaceFields();});
  $$('[data-remove-member]').forEach(b=>b.onclick=async()=>{const m=member(b.dataset.removeMember);if(await confirmAction(`Remove ${m.name} from this workspace? Their tasks go to ${m.managerId&&m.managerId!==state.me.id?'their manager':'you'}, unless others share them.`,'Remove'))attempt(async()=>{await api(`/members/${m.id}`,'DELETE');await loadMembers();toast('Person removed.');});});
});}
const roleOptions=chosen=>['MEMBER','MANAGER','ADMIN'].map(r=>option(r,roleName(r),r===chosen)).join('');
/** Role and department are for tech admins; managers only decide about groups, in their own department. */
function placeFields(m){
  const managers=state.members.filter(x=>x.role==='MANAGER'&&x.id!==m.id),chosen=m.id?m.managerId:managers.length===1?managers[0].id:null;
  return `${isAdmin()?`<div class="form-two"><label>Role<select name="role">${roleOptions(m.role)}</select></label><label data-for="MEMBER">Department<select name="managerId">${option('','No department',!chosen)}${managers.map(x=>option(x.id,x.department===x.name+'’s team'?x.department:`${x.department} (${x.name})`,x.id===chosen)).join('')}</select></label><label data-for="MANAGER">Department name<input name="department" value="${escapeHtml(m.departmentName||'')}" maxlength="80" placeholder="e.g. Sales"></label></div>`:''}
    <label class="check" data-for="MEMBER"><input type="checkbox" name="manageGroups" ${m.manageGroups?'checked':''}> <span>Can add, change, move and delete groups on boards</span></label>`;
}
function bindPlaceFields(){
  const role=$('#modalForm').elements.role;if(!role)return;
  const show=()=>$$('#modalForm [data-for]').forEach(l=>{const on=l.dataset.for===role.value;l.classList.toggle('hidden',!on);l.querySelector('input,select').disabled=!on;});
  role.onchange=show;show();
}
const personBody=f=>({...f,manageGroups:f.manageGroups==='on'});
function openMemberForm(){formModal('Add a person',`<label>Full name<input name="name" required minlength="2" maxlength="120" autofocus></label><label>Email address<input name="email" type="email" required></label><label>First password<input name="password" type="password" minlength="10" required autocomplete="new-password"><small>At least 10 characters. Share it with them privately; they can change it from their profile.</small></label>${isAdmin()?'':'<p class="fine-print">They join your department as an employee.</p>'}${placeFields({role:'MEMBER'})}`,'Add person',async f=>{await api('/members','POST',personBody(f));toast('Person added.');return()=>showView('team');});bindPlaceFields();}

// ---- Company profile
async function loadCompany(){return attempt(async()=>{
  const company=await api('/company'),form=$('#companyForm');
  for(const key of ['name','address','phone','email','website','gstin'])form.elements[key].value=company[key];
  $('#companyHeading').textContent=company.name;$('#companyCodeText').textContent='Company code: '+company.code;
  $('#logoPreview').classList.toggle('hidden',!company.logo);if(company.logo)$('#logoPreview').src=company.logo;
  $('#setLogo').textContent=company.logo?'Change logo':'Add logo';$('#removeLogo').classList.toggle('hidden',!company.logo);
});}
async function companyChanged(text){state.me=await api('/me');showIdentity();await loadCompany();toast(text);}
if($('#companyForm')){
  onSubmit('#companyForm',async f=>{await api('/company','PUT',f);await companyChanged('Company profile saved.');});
  $('#setLogo').onclick=()=>choosePicture('/company/logo',()=>companyChanged('Logo saved.'));
  $('#removeLogo').onclick=()=>attempt(async()=>{await api('/company/logo','DELETE');await companyChanged('Logo removed.');});
}

// ---- Billing, support
const money=paise=>'₹'+(paise/100).toFixed(2);
const price=p=>'₹'+(p.pricePaise/100).toLocaleString('en-IN',{minimumFractionDigits:p.pricePaise%100?2:0});
/** Validity dates always read like 05 Jan 2027, whatever the browser's language. */
const validDate=d=>{const x=new Date(d);return `${String(x.getDate()).padStart(2,'0')} ${'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'.split(' ')[x.getMonth()]} ${x.getFullYear()}`;};
const upTo=(limit,one,many)=>limit==null?`Unlimited ${many}`:`Up to ${limit} ${limit===1?one:many}`;
const used=(n,limit,one,many)=>limit==null?`${n} ${n===1?one:many}`:`${n} of ${limit} ${limit===1?one:many}`;
const setupRoles=p=>['Tech admins',p.managersSetUpBoards&&'managers',p.employeesSetUpBoards&&'chosen employees'].filter(Boolean).join(', ');
async function loadBilling(){return attempt(async()=>{
  const [b,payments]=await Promise.all([api('/billing'),api('/billing/payments')]);const trial=b.status==='TRIAL';
  $('#billingStatus').textContent=b.hasAccess?(trial?'Trial':'Active'):'Access paused';$('#billingPlan').textContent=trial?'30-day trial':b.limits.name+' plan';
  $('#billingDetails').textContent=(!b.validUntil?'':b.hasAccess?`Valid until ${validDate(b.validUntil)}.`:`${b.status==='SUSPENDED'?'Paused':`Ended on ${validDate(b.validUntil)}`}. Buy a plan below to keep editing.`)+(b.upcomingPlan?` The ${b.upcomingPlan} plan is paid for and follows, valid until ${validDate(b.upcomingUntil)}.`:b.hasAccess&&!trial?' You keep these limits until then. A plan you buy now starts after that.':'');
  $('#billingDetails').textContent+=` You use ${used(b.people,b.limits.maxPeople,'person','people')} and ${used(b.boards,b.limits.maxBoards,'board','boards')}.`;
  $('#planList').innerHTML=b.plans.map((p,i)=>`<article class="panel plan-card"><h2>${escapeHtml(p.name)}</h2><p>${escapeHtml(p.description)}</p><div class="plan-price">${price(p)} <small>per workspace, per month</small></div><ul><li>${upTo(p.maxPeople,'person','people')}</li><li>${upTo(p.maxBoards,'board','boards')}</li><li>${setupRoles(p)} can change boards and groups</li></ul><button class="btn btn-primary btn-wide" data-plan="${escapeHtml(p.planKey)}">Choose ${escapeHtml(p.name)}${i<2?`<kbd class="hint" aria-hidden="true">${i+1}</kbd>`:''}</button></article>`).join('')||empty('No plans are on sale right now.');
  $$('[data-plan]').forEach(x=>x.onclick=()=>checkout(x.dataset.plan));
  $('#billingDays').textContent=trial?b.daysRemaining:'';$('#billingDaysLabel').textContent=trial?'days left':'';
  $('#paymentHistoryRows').innerHTML=payments.length?`<div class="table-scroll"><table class="data-table"><thead><tr><th>Plan</th><th>Amount</th><th>Status</th><th>Date</th></tr></thead><tbody>${payments.map(p=>`<tr><td>${titleCase(escapeHtml(p.plan))}</td><td>${money(p.amountPaise)}</td><td>${titleCase(escapeHtml(p.status))}</td><td>${new Date(p.createdAt).toLocaleDateString()}</td></tr>`).join('')}</tbody></table></div>`:empty('No payments yet.');
});}
async function checkout(plan){return attempt(async()=>{
  const order=await api('/billing/checkout','POST',{plan});
  await new Promise((ok,fail)=>{const s=document.createElement('script');s.src='https://checkout.razorpay.com/v1/checkout.js';s.onload=ok;s.onerror=()=>fail(new Error('Could not load Razorpay checkout. Check your connection.'));document.head.append(s);});
  new Razorpay({key:order.keyId,amount:order.amount,currency:order.currency,name:order.name,description:order.description,order_id:order.orderId,theme:{color:'#0d6b5f'},modal:{ondismiss:()=>toast('Checkout closed.','error')},
    handler:r=>attempt(async()=>{const done=await api('/billing/verify','POST',{orderId:r.razorpay_order_id,paymentId:r.razorpay_payment_id,signature:r.razorpay_signature});toast(done.message);await loadBilling();})}).open();
});}
async function loadTickets(){return attempt(async()=>{
  state.tickets=await api('/support');const owner=state.me.platformRole==='PLATFORM_OWNER';
  $('#ticketList').innerHTML=state.tickets.map(t=>`<article class="row" data-row tabindex="0"><div class="row-main"><b>${escapeHtml(t.subject)}</b><p>${escapeHtml(t.message)}</p><small>${titleCase(escapeHtml(t.category||'General'))}, ${new Date(t.createdAt).toLocaleString()}</small></div><span class="chip ${t.status==='RESOLVED'?'good':''}">${titleCase(escapeHtml(t.status))}</span>${owner&&t.status!=='RESOLVED'?`<button class="text-link" data-primary data-resolve-ticket="${t.id}">Resolve</button>`:''}</article>`).join('')||empty('No requests yet.');
  $$('[data-resolve-ticket]').forEach(b=>b.onclick=()=>attempt(async()=>{await api(`/support/${b.dataset.resolveTicket}`,'PATCH',{status:'RESOLVED'});await loadTickets();toast('Request resolved.');}));
});}
function openTicketForm(){formModal('New support request',`<label>Subject<input name="subject" placeholder="Briefly describe the issue" required autofocus></label><label>Category<select name="category">${['GENERAL','BUG','BILLING','ACCOUNT','FEATURE_REQUEST'].map(c=>option(c,titleCase(c))).join('')}</select></label><label>What happened?<textarea name="message" placeholder="Steps to reproduce, or anything that helps us understand" required maxlength="6000"></textarea></label>`,'Send request',async f=>{const t=await api('/support','POST',f);return async()=>{await showView('support');openTicketFiles(t.id);};});}
function openTicketFiles(id){
  showModal('Attach files',`<p>Your request was sent. Add screenshots, documents or videos if they help, up to 20 MB each.</p><form id="supportFileForm" class="inline-add"><input type="file" name="file" aria-label="File to attach" required autofocus><button class="btn btn-primary" type="submit">Upload</button></form><div class="modal-footer"><button type="button" class="btn btn-secondary" data-close>Done</button></div>`);
  onSubmit('#supportFileForm',async(f,form)=>{await api(`/support/${id}/attachments`,'POST',new FormData(form));form.reset();toast('File uploaded.');});
}

// ---- Platform console
function openPlanForm(plan){
  const p=plan||{name:'',description:'',maxPeople:null,maxBoards:null,managersSetUpBoards:true,employeesSetUpBoards:false,onSale:true},trial=p.planKey==='TRIAL';
  const tick=(name,label,on)=>`<label class="check-line"><input type="checkbox" name="${name}" ${on?'checked':''}><span>${label}</span></label>`;
  formModal(plan?`Edit ${p.name}`:'New plan',`<label>Plan name<input name="name" value="${escapeHtml(p.name)}" required minlength="2" maxlength="60" autofocus></label><label>Description<input name="description" value="${escapeHtml(p.description)}" maxlength="300"></label>
    ${trial?'':`<label>Price per month, in rupees<input name="price" type="number" min="1" max="1000000" step="0.01" value="${p.pricePaise?p.pricePaise/100:''}" required></label>`}
    <div class="form-two"><label>People allowed<input name="maxPeople" type="number" min="1" max="999999" value="${p.maxPeople??''}" placeholder="No limit"></label><label>Boards allowed<input name="maxBoards" type="number" min="1" max="999999" value="${p.maxBoards??''}" placeholder="No limit"></label></div>
    <fieldset class="check-list"><legend>Who can change how boards are set up</legend><p class="fine-print">Tech admins always can. Everyone can still work on tasks.</p>${tick('managersSetUpBoards','Managers can change boards and groups',p.managersSetUpBoards)}${tick('employeesSetUpBoards','Managers can let chosen employees change groups',p.employeesSetUpBoards)}</fieldset>
    ${trial?'':tick('onSale','On sale: companies can choose this plan',p.onSale)}`,plan?'Save plan':'Create plan',async f=>{
      for(const box of ['managersSetUpBoards','employeesSetUpBoards','onSale'])f[box]=box in f;
      await api('/platform/plans'+(plan?'/'+plan.id:''),plan?'PUT':'POST',f);toast(plan?'Plan saved.':'Plan created.');return loadPlatform;});
}
function openAssignForm(w,plans){
  const month=new Date(),today=isoDate(month);month.setMonth(month.getMonth()+1);
  formModal(`Set plan for ${w.name}`,`<p>${escapeHtml(w.plan)}${w.validUntil?`, valid until ${validDate(w.validUntil)}`:''}. The plan you choose replaces it now.</p>
    <label>Plan<select name="plan" autofocus>${plans.filter(p=>p.planKey!=='TRIAL').map(p=>option(p.planKey,`${p.name}, ${price(p)} per month${p.onSale?'':' (hidden)'}`,p.name===w.plan)).join('')}</select></label>
    <div class="form-two"><label>Valid until<input name="validUntil" type="date" min="${today}" value="${isoDate(month)}" required><small id="assignDate"></small></label><label>Amount received, in rupees<input name="amount" type="number" min="0" max="1000000" step="0.01" placeholder="0"><small>Cash or bank transfer. Shown in payments.</small></label></div>`,'Set plan',async f=>{
      const r=await api(`/platform/workspaces/${w.id}/plan`,'PUT',f);toast(`${w.name} has ${r.plan} until ${validDate(r.validUntil)}.`);return loadPlatform;});
  const date=$('#modalForm').elements.validUntil,show=()=>{$('#assignDate').textContent=date.value?validDate(date.value+'T00:00:00'):'';};date.oninput=show;show();
}
async function loadPlatform(){return attempt(async()=>{
  const [p,payments,workspaces,users,plans]=await Promise.all(['overview','payments','workspaces','users','plans'].map(x=>api('/platform/'+x)));
  $('#platformUsers').textContent=p.users;$('#platformWorkspaces').textContent=p.workspaces;$('#platformTrials').textContent=p.trials;$('#platformTickets').textContent=p.openTickets;
  const day=d=>new Date(d).toLocaleDateString(),none=(n,t)=>`<tr><td colspan="${n}" class="table-empty">${t}</td></tr>`;
  $('#platformWorkspaceRows').innerHTML=workspaces.map(w=>`<tr><td><b>${escapeHtml(w.name)}</b><br><small>${escapeHtml(w.code||'#'+w.id)}</small></td><td>${escapeHtml(w.ownerName)}<br><small>${escapeHtml(w.ownerEmail)}</small></td><td>${escapeHtml(w.plan)}</td><td><span class="chip ${w.hasAccess?'good':''}">${titleCase(escapeHtml(w.status))}${w.hasAccess?'':', no access'}</span></td><td class="nowrap">${w.validUntil?validDate(w.validUntil):'–'}</td><td><button class="text-link" data-primary data-set-plan="${w.id}">Set plan</button></td></tr>`).join('')||none(6,'No workspaces.');
  $$('[data-set-plan]').forEach(b=>b.onclick=()=>openAssignForm(workspaces.find(w=>w.id===Number(b.dataset.setPlan)),plans.map(x=>x.plan)));
  $('#platformPlanRows').innerHTML=plans.map(({plan:x,companies})=>`<tr data-row tabindex="0"><td><b>${escapeHtml(x.name)}</b><br><small>${escapeHtml(x.description)}</small></td><td>${x.pricePaise?price(x):'Free'}</td><td>${x.maxPeople??'No limit'}</td><td>${x.maxBoards??'No limit'}</td><td>${setupRoles(x)}</td><td>${companies}</td><td><span class="chip ${x.onSale?'good':''}">${x.planKey==='TRIAL'?'New companies':x.onSale?'On sale':'Hidden'}</span></td><td><button class="text-link" data-primary data-edit-plan="${x.id}">Edit</button></td></tr>`).join('');
  $$('[data-edit-plan]').forEach(b=>b.onclick=()=>openPlanForm(plans.find(x=>x.plan.id===Number(b.dataset.editPlan)).plan));
  $('#platformUserRows').innerHTML=users.map(u=>`<tr data-row tabindex="0"><td><b>${escapeHtml(u.name)}</b><br><small>${escapeHtml(u.email)}</small></td><td>${titleCase(escapeHtml(u.platformRole))}</td><td>${day(u.createdAt)}</td><td><span class="chip ${u.enabled?'good':''}">${u.enabled?'Enabled':'Disabled'}</span></td><td>${u.platformRole==='PLATFORM_OWNER'?'Protected':`<button class="text-link" data-primary data-user-enabled="${u.id}" data-enabled="${u.enabled}">${u.enabled?'Disable':'Enable'}</button>`}</td></tr>`).join('')||none(5,'No accounts.');
  $('#platformPaymentRows').innerHTML=payments.map(r=>`<tr data-row tabindex="0"><td>#${r.workspaceId}</td><td>${titleCase(escapeHtml(r.plan))}</td><td>${money(r.amountPaise)}</td><td><span class="chip">${titleCase(escapeHtml(r.status))}</span></td><td>${day(r.createdAt)}</td><td>${r.status==='PAID'?`<button class="text-link danger" data-primary data-refund="${r.id}">Refund</button>`:''}</td></tr>`).join('')||none(6,'No payments.');
  $$('[data-user-enabled]').forEach(b=>b.onclick=async()=>{const on=b.dataset.enabled!=='true',word=on?'Enable':'Disable';if(await confirmAction(`${word} this account?`,word))attempt(async()=>{await api(`/platform/users/${b.dataset.userEnabled}`,'PATCH',{enabled:on});await loadPlatform();toast(`Account ${on?'enabled':'disabled'}.`);});});
  $$('[data-refund]').forEach(b=>b.onclick=async()=>{if(await confirmAction('Send a full refund for this payment through Razorpay? The company loses the plan this payment bought.','Refund'))attempt(async()=>{await api(`/platform/payments/${b.dataset.refund}/refund`,'POST',{});await loadPlatform();toast('Refund accepted by Razorpay.');});});
});}

// ---- Live updates
function setupRealtime(){
  const show=(text,on)=>{$('#liveStatus').innerHTML=`<i></i> ${text}`;$('#liveStatus').classList.toggle('on',!!on);};
  if(!window.SockJS||!window.Stomp)return show('Offline');
  const sock=new SockJS('/ws');state.stomp=Stomp.over(sock);state.stomp.debug=()=>{};
  const lost=()=>show('Offline');
  state.stomp.connect({},()=>{show('Live',true);
    state.workspaceSubscription=state.stomp.subscribe(`/topic/workspaces/${state.me.workspace.id}`,async()=>{await loadBoards();liveRefresh();});
    subscribeBoards();},lost);
}
/** Reloads what is on screen after someone changes it, but never redraws the board in the middle of a drag. */
function liveRefresh(){
  if(state.dragged||state.draggedColumn){state.refreshAfterDrag=true;return;}
  if(['board','overview'].includes(state.view))VIEWS[state.view]();
}
/** Listens to every board on screen, and to no other. */
function subscribeBoards(){
  if(!state.stomp?.connected)return;
  for(const [id,subscription] of state.subscriptions)if(!state.boardIds.includes(id)){subscription.unsubscribe();state.subscriptions.delete(id);}
  for(const id of state.boardIds)if(!state.subscriptions.has(id))state.subscriptions.set(id,state.stomp.subscribe(`/topic/boards/${id}`,()=>{liveRefresh();setTimeout(loadNotifications,1500);}));
}

// ---- Shell
$('#menuToggle').onclick=()=>{$('#sidebar').classList.add('open');$('#mobileScrim').classList.add('show');};
$('#closeSidebar').onclick=$('#mobileScrim').onclick=closeSidebar;
function toggleTheme(){const next=document.documentElement.dataset.theme==='dark'?'light':'dark';document.documentElement.dataset.theme=next;localStorage.setItem('forgeboard-theme',next);}
document.addEventListener('DOMContentLoaded',bootstrap);
