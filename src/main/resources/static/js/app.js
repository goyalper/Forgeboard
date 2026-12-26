/* ForgeBoard client: data always comes from the server. Keyboard shortcuts live in shortcuts.js, the profile page in profile.js. */
const API='/api';
const state={me:null,boards:[],boardId:null,columns:[],tasks:[],members:[],tickets:[],view:'overview',boardView:'kanban',stomp:null,subscription:null,workspaceSubscription:null,dragged:null,focusTask:null,taskId:null,locks:[],lockRenewal:null,calendarMonth:startOfMonth(),notifications:[]};
const $=s=>document.querySelector(s); const $$=s=>[...document.querySelectorAll(s)];
const escapeHtml=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const icon=n=>`<svg class="i" aria-hidden="true"><use href="#i-${n}"/></svg>`;
const empty=text=>`<div class="empty-state">${text}</div>`;
const titleCase=v=>{const s=String(v||'').replaceAll('_',' ').toLowerCase();return s.charAt(0).toUpperCase()+s.slice(1);};
const priorityTag=p=>`<span class="priority p-${escapeHtml(p)}">${titleCase(escapeHtml(p))}</span>`;
const PRIORITIES=['LOW','MEDIUM','HIGH','URGENT'];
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
  if(!res.ok)throw new Error(typeof data==='string'?data:(data.error||data.message||'Something went wrong.'));
  return data;
}
/** Runs an action and shows its error, if any, as a message. */
async function attempt(action){try{return await action();}catch(e){toast(e.message,'error');}}
function toast(message,type='success'){
  const el=document.createElement('div');el.className='toast '+type;el.textContent=message;
  const stack=$('#toastStack');stack.append(el);
  // Reopening puts the messages above any dialog that is open.
  if(stack.hidePopover){if(stack.matches(':popover-open'))stack.hidePopover();stack.showPopover();}
  setTimeout(()=>el.remove(),4200);
}
function initials(name){return (name||'?').trim().split(/\s+/).slice(0,2).map(x=>x[0]).join('').toUpperCase();}
function avatar(name,color,size=''){return name&&name!=='Unassigned'?`<span class="avatar ${size}" style="${/^#[0-9a-f]{6}$/i.test(color||'')?'background:'+color:''}" title="${escapeHtml(name)}">${escapeHtml(initials(name))}</span>`:`<span class="avatar none ${size}" title="Unassigned">–</span>`;}
function friendlyDate(date){return date?new Date(date+'T00:00:00').toLocaleDateString(undefined,{month:'short',day:'numeric'}):'No due date';}
function isoDate(d){return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;}

// ---- Views, dialogs
const VIEWS={overview:loadOverview,board:refreshBoard,calendar:loadCalendar,history:loadHistory,analytics:loadAnalytics,team:loadMembers,billing:loadBilling,support:loadTickets,profile:()=>loadProfile(),platform:loadPlatform};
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
    state.me=await api('/me');showIdentity();
    await Promise.all([loadBoards(),loadMembers()]);
    if(!isAdmin())$$('[data-cmd="member.new"]').forEach(b=>b.classList.add('hidden'));
    setupRealtime();loadNotifications();
    const params=new URLSearchParams(location.search);history.replaceState(null,'',location.pathname);
    if(params.has('task'))return openTaskAnywhere(Number(params.get('task')));
    if(params.has('google')){showView('profile');return params.get('google')==='connected'?toast('Google connected. You can now sign in with it.'):toast('Choose the Google account that uses '+state.me.email+'. If that account is already connected elsewhere, disconnect it there first.','error');}
    await showView($('#view-'+params.get('view'))?params.get('view'):'overview');
  });
}
function showIdentity(){
  $('#sidebarName').textContent=$('#greetingName').textContent=state.me.name;$('#sidebarEmail').textContent=state.me.email;
  for(const id of ['#sidebarAvatar','#topAvatar','#profileAvatar']){$(id).textContent=initials(state.me.name);$(id).style.background=state.me.avatarColor||'';}
}
async function openTaskAnywhere(id,boardId){
  if(!boardId)boardId=(await api(`/tasks/${id}`)).boardId;
  state.boardId=boardId;await showView('board');await openTask(id);
}

// ---- Overview
async function loadBoards(){
  state.boards=await api('/boards');
  if(!state.boards.some(b=>b.id===state.boardId))state.boardId=state.boards[0]?.id??null;
  $('#boardSelect').innerHTML=state.boards.map(b=>`<option value="${b.id}">${escapeHtml(b.name)}</option>`).join('');
  $('#boardSelect').value=String(state.boardId??'');
}
async function loadOverview(){return attempt(async()=>{
  const [a,due]=await Promise.all([api('/analytics'),api('/due')]);
  $('#statBoards').textContent=a.boards;$('#statTasks').textContent=a.tasks;$('#statOverdue').textContent=a.overdue;$('#statOverdue').classList.toggle('late',a.overdue>0);
  $('#statCompletion').textContent=a.completionPercent+'%';$('#statCompletedText').textContent=`of tasks finished (${a.completed} of ${a.tasks})`;$('#statProgressBar').style.width=a.completionPercent+'%';
  const today=isoDate(new Date());
  $('#dueList').innerHTML=due.map(t=>`<button class="row" data-row data-open-task="${t.id}" data-board="${t.boardId}"><span class="dot p-${escapeHtml(t.priority)}" title="${titleCase(t.priority)} priority"></span><span class="row-main"><b>${escapeHtml(t.title)}</b><small>${escapeHtml(t.board)}</small></span><span class="row-end ${t.dueDate<today?'overdue':''}">${t.dueDate<today?'Late, ':''}${t.dueDate===today?'Today':friendlyDate(t.dueDate)}</span></button>`).join('')||empty('Nothing is due this week.');
  $('#overviewBoardList').innerHTML=state.boards.slice(0,6).map(b=>`<button class="row" data-row data-open-board="${b.id}">${icon('board')}<span class="row-main"><b>${escapeHtml(b.name)}</b>${b.description?`<small>${escapeHtml(b.description)}</small>`:''}</span></button>`).join('')||empty('No boards yet. Create one to get started.');
  const mix=[...PRIORITIES].reverse().map(p=>[p,a.priorities[p]||0]);
  $('#priorityMix').innerHTML=`<div class="mix-bar">${mix.filter(m=>m[1]).map(([p,n])=>`<i class="p-${p}" style="flex:${n}"></i>`).join('')}</div><div class="mix-key">${mix.map(([p,n])=>`<div>${priorityTag(p)}<b>${n}</b></div>`).join('')}</div>`;
});}
document.addEventListener('click',e=>{
  const task=e.target.closest('[data-open-task]'),board=e.target.closest('[data-open-board]');
  if(task)attempt(()=>openTaskAnywhere(Number(task.dataset.openTask),Number(task.dataset.board)));
  if(board){state.boardId=Number(board.dataset.openBoard);showView('board');}
});

// ---- Board
async function refreshBoard(){return attempt(async()=>{
  await loadBoards();
  const board=state.boards.find(b=>b.id===state.boardId);
  if(!board){state.columns=[];state.tasks=[];$('#boardDescription').textContent=$('#taskCountLabel').textContent='';$('#listRoot').classList.add('hidden');$('#boardRoot').classList.remove('hidden');$('#boardRoot').innerHTML=empty('No boards yet. Create your first board to get started.');return;}
  [state.columns,state.tasks]=await Promise.all([api(`/boards/${board.id}/columns`),api(`/boards/${board.id}/tasks`)]);
  $('#boardDescription').textContent=board.description?board.description.replace(/([^.!?])$/,'$1.'):'';
  $('#taskCountLabel').textContent=`${state.tasks.length} ${state.tasks.length===1?'task':'tasks'} in ${state.columns.length} ${state.columns.length===1?'group':'groups'}.`;
  renderBoard();subscribeBoard();
});}
function filteredTasks(){const q=$('#boardSearch').value.toLowerCase().trim();return state.tasks.filter(t=>!q||`${t.title} ${t.description} ${t.assignee} ${t.priority}`.toLowerCase().includes(q));}
function columnTasks(tasks,id){return tasks.filter(t=>t.columnId===id).sort((a,b)=>(a.position??0)-(b.position??0)||a.id-b.id);}
function renderBoard(){
  const focused=state.focusTask??document.activeElement?.closest?.('[data-task]')?.dataset.task;state.focusTask=null;
  const tasks=filteredTasks(),list=state.boardView==='list';
  $('#boardRoot').classList.toggle('hidden',list);$('#listRoot').classList.toggle('hidden',!list);
  if(list)renderList(tasks);
  else{
    const scroll=new Map($$('.column').map(c=>[c.dataset.col,c.querySelector('.task-list').scrollTop]));
    $('#boardRoot').innerHTML=state.columns.map(col=>{const rows=columnTasks(tasks,col.id);return `<section class="column" data-col="${col.id}" aria-label="${escapeHtml(col.name)}"><div class="column-head" draggable="true" data-column-drag="${col.id}" title="Drag to reorder group"><strong>${escapeHtml(col.name)}</strong><span class="column-count">${rows.length}</span><button class="icon-btn" data-column-menu="${col.id}" aria-label="Edit group ${escapeHtml(col.name)}" title="Edit group (G)">${icon('more')}</button></div><div class="task-list" data-drop="${col.id}">${rows.map(taskCard).join('')||'<div class="column-empty">No tasks here</div>'}</div><button class="column-add" data-add-task="${col.id}">Add a task</button></section>`;}).join('')||empty('This board has no groups yet. Add a group to begin.');
    $$('.column').forEach(c=>{c.querySelector('.task-list').scrollTop=scroll.get(c.dataset.col)||0;});
    bindBoardEvents();
  }
  if(focused)$(`#view-board [data-task="${focused}"]`)?.focus();
}
function assigneeAvatar(name){return avatar(name,state.members.find(m=>m.name===name)?.avatarColor,'mini');}
const isLate=t=>t.dueDate&&t.dueDate<isoDate(new Date());
const repeats=t=>t.recurrenceType&&t.recurrenceType!=='NONE';
function taskCard(t){return `<article class="task-card" draggable="true" tabindex="0" role="button" data-task="${t.id}"><b class="task-card-title">${escapeHtml(t.title)}${repeats(t)?` <span title="Repeats">${icon('repeat')}</span>`:''}</b>${t.description?`<p class="task-card-desc">${escapeHtml(t.description)}</p>`:''}<div class="task-card-footer">${priorityTag(t.priority)}${t.dueDate?`<span class="${isLate(t)?'overdue':''}">${friendlyDate(t.dueDate)}</span>`:''}${assigneeAvatar(t.assignee)}</div></article>`;}
function renderList(tasks){
  $('#listRoot').innerHTML=`<table class="data-table"><thead><tr><th>Task</th><th>Group</th><th>Priority</th><th>Assignee</th><th>Due date</th></tr></thead><tbody>${tasks.map(t=>`<tr data-task="${t.id}" data-row tabindex="0"><td><b>${escapeHtml(t.title)}</b></td><td>${escapeHtml(state.columns.find(c=>c.id===t.columnId)?.name||'–')}</td><td>${priorityTag(t.priority)}</td><td>${escapeHtml(t.assignee||'Unassigned')}</td><td class="${isLate(t)?'overdue':''}">${friendlyDate(t.dueDate)}</td></tr>`).join('')||'<tr><td colspan="5" class="table-empty">No matching tasks.</td></tr>'}</tbody></table>`;
  $$('#listRoot [data-task]').forEach(row=>row.onclick=()=>openTask(Number(row.dataset.task)));
}
async function moveTask(id,columnId,position){return attempt(async()=>{await api(`/tasks/${id}/move`,'POST',{columnId,position});await refreshBoard();});}
async function moveColumn(id,to){return attempt(async()=>{
  const next=[...state.columns],from=next.findIndex(c=>c.id===id);if(from<0||to<0||to>=next.length||from===to)return;
  next.splice(to,0,next.splice(from,1)[0]);
  for(let i=0;i<next.length;i++)await api(`/columns/${next[i].id}`,'PATCH',{position:i});
  await refreshBoard();
});}
function bindBoardEvents(){
  const clear=card=>card.classList.remove('drop-before','drop-after');
  const lowerHalf=(e,card)=>{const r=card.getBoundingClientRect();return e.clientY>=r.top+r.height/2;};
  $$('.task-card').forEach(card=>{
    const id=Number(card.dataset.task);
    card.onclick=()=>openTask(id);
    card.ondragstart=e=>{state.dragged=id;card.classList.add('dragging');e.dataTransfer.effectAllowed='move';e.dataTransfer.setData('text/plain',String(id));};
    card.ondragend=()=>{state.dragged=null;card.classList.remove('dragging');$$('.task-card').forEach(clear);};
    card.ondragover=e=>{if(!state.dragged||state.dragged===id)return;e.preventDefault();const after=lowerHalf(e,card);card.classList.toggle('drop-after',after);card.classList.toggle('drop-before',!after);};
    card.ondragleave=()=>clear(card);
    card.ondrop=e=>{e.preventDefault();e.stopPropagation();if(!state.dragged||state.dragged===id)return;
      const list=card.closest('[data-drop]'),others=[...list.querySelectorAll('[data-task]')].filter(x=>Number(x.dataset.task)!==state.dragged);
      moveTask(state.dragged,Number(list.dataset.drop),others.indexOf(card)+(lowerHalf(e,card)?1:0));};
  });
  $$('[data-drop]').forEach(list=>{
    list.ondragover=e=>{if(!state.dragged)return;e.preventDefault();list.classList.add('drop-active');};
    list.ondragleave=e=>{if(!list.contains(e.relatedTarget))list.classList.remove('drop-active');};
    list.ondrop=e=>{list.classList.remove('drop-active');if(!state.dragged)return;e.preventDefault();moveTask(state.dragged,Number(list.dataset.drop),list.querySelectorAll('[data-task]').length);};
  });
  $$('[data-add-task]').forEach(b=>b.onclick=()=>openTaskForm(Number(b.dataset.addTask)));
  $$('[data-column-menu]').forEach(b=>b.onclick=()=>openColumnMenu(Number(b.dataset.columnMenu)));
  let dragged=null;
  $$('[data-column-drag]').forEach(head=>{
    head.ondragstart=e=>{dragged=Number(head.dataset.columnDrag);e.dataTransfer.setData('text/plain',String(dragged));e.dataTransfer.effectAllowed='move';};
    head.ondragend=()=>{dragged=null;$$('.column').forEach(c=>c.classList.remove('column-reorder-target'));};
  });
  $$('.column').forEach(target=>{
    const id=Number(target.dataset.col);
    target.ondragover=e=>{if(!dragged||dragged===id)return;e.preventDefault();target.classList.add('column-reorder-target');};
    target.ondragleave=()=>target.classList.remove('column-reorder-target');
    target.addEventListener('drop',e=>{if(!dragged||dragged===id)return;e.preventDefault();moveColumn(dragged,state.columns.findIndex(c=>c.id===id));});
  });
}
function openColumnMenu(id){
  const col=state.columns.find(c=>c.id===id);if(!col)return;
  formModal('Edit group',`<label>Group name<input name="name" value="${escapeHtml(col.name)}" required autofocus></label>`,'Save group',async f=>{await api(`/columns/${id}`,'PATCH',f);toast('Group updated.');return refreshBoard;},'<button type="button" class="btn btn-danger left" data-cmd="dialog.delete" id="deleteColumn">Delete group</button>');
  $('#deleteColumn').onclick=()=>attempt(async()=>{if(!await confirmAction(`Delete the group “${col.name}”? It must be empty.`))return;await api(`/columns/${id}`,'DELETE');closeModal();await refreshBoard();toast('Group deleted.');});
}
function openGroupForm(){if(!state.boardId)return toast('Create a board first.','error');formModal('Add a group','<label>Group name<input name="name" required autofocus placeholder="e.g. Waiting on client"></label>','Add group',async f=>{await api(`/boards/${state.boardId}/columns`,'POST',f);toast('Group added.');return refreshBoard;});}
const boardFields=(b={})=>`<label>Board name<input name="name" value="${escapeHtml(b.name||'')}" placeholder="e.g. Website redesign" required maxlength="100" autofocus></label><label>Description<textarea name="description" placeholder="What is this board for?">${escapeHtml(b.description||'')}</textarea></label>`;
function openBoardForm(){formModal('New board',boardFields(),'Create board',async f=>{state.boardId=(await api('/boards','POST',f)).id;toast('Board created.');return()=>showView('board');});}
function editBoard(){const b=state.boards.find(x=>x.id===state.boardId);if(b)formModal('Edit board',boardFields(b),'Save board',async f=>{await api(`/boards/${b.id}`,'PATCH',f);toast('Board updated.');return refreshBoard;});}
async function deleteBoard(){const b=state.boards.find(x=>x.id===state.boardId);if(!b||!await confirmAction(`Permanently delete “${b.name}” with all its tasks, comments and files?`))return;await attempt(async()=>{await api(`/boards/${b.id}`,'DELETE');state.boardId=null;await refreshBoard();toast('Board deleted.');});}
$('#boardSelect').onchange=e=>{state.boardId=Number(e.target.value);refreshBoard();};
$('#boardSearch').oninput=renderBoard;
function setBoardView(view){state.boardView=view;$$('[data-board-view]').forEach(x=>{x.classList.toggle('selected',x.dataset.boardView===view);x.setAttribute('aria-pressed',x.dataset.boardView===view);});renderBoard();}
$$('[data-board-view]').forEach(b=>b.onclick=()=>setBoardView(b.dataset.boardView));

// ---- Tasks
const option=(value,label,chosen)=>`<option value="${escapeHtml(value)}" ${chosen?'selected':''}>${escapeHtml(label)}</option>`;
function taskFields(t,locked=''){
  const names=[...new Set(['Unassigned',...state.members.map(m=>m.name),t.assignee||'Unassigned'])];
  return `<label>Task name<input name="title" value="${escapeHtml(t.title||'')}" placeholder="What needs to get done?" required maxlength="240" ${locked||'autofocus'}></label>
  <label>Description<textarea name="description" placeholder="Details, context or acceptance criteria" ${locked}>${escapeHtml(t.description||'')}</textarea></label>
  <div class="form-two"><label>Group<select name="columnId">${state.columns.map(c=>option(c.id,c.name,t.columnId===c.id)).join('')}</select></label><label>Priority<select name="priority">${PRIORITIES.map(p=>option(p,titleCase(p),(t.priority||'MEDIUM')===p)).join('')}</select></label></div>
  <div class="form-two"><label>Assignee<select name="assignee">${names.map(n=>option(n,n,(t.assignee||'Unassigned')===n)).join('')}</select></label><label>Due date<input type="date" name="dueDate" value="${t.dueDate||''}"></label></div>
  <details class="repeat-box" ${repeats(t)?'open':''}><summary>Repeat and reminder</summary>
    <div class="form-two"><label>Repeat<select name="recurrenceType">${[['NONE','Does not repeat'],['DAILY','Daily'],['WEEKLY','Weekly'],['MONTHLY','Monthly'],['YEARLY','Yearly']].map(([v,l])=>option(v,l,(t.recurrenceType||'NONE')===v)).join('')}</select></label><label>Every<input type="number" name="recurrenceInterval" min="1" max="365" value="${t.recurrenceInterval||1}"></label></div>
    <div class="form-two"><label>Repeat until<input type="date" name="recurrenceEndDate" value="${t.recurrenceEndDate||''}"></label></div>
    <label class="check"><input type="checkbox" name="reminderEnabled" ${t.reminderEnabled!==false?'checked':''}> Remind the assignee one day before</label>
    <p class="fine-print">The next task is created when this one moves to a Done, Completed or Closed group.</p></details>`;
}
const taskBody=f=>({...f,columnId:Number(f.columnId),recurrenceInterval:Number(f.recurrenceInterval||1),reminderEnabled:f.reminderEnabled==='on'});
function openTaskForm(columnId){formModal('New task',taskFields({columnId}),'Create task',async f=>{const t=await api(`/boards/${state.boardId}/tasks`,'POST',taskBody(f));state.focusTask=t.id;toast('Task created.');return()=>showView('board');});}
async function newTask(){
  if(!state.boardId)return toast('Create a board first.','error');
  const column=Number(document.activeElement?.closest?.('.column')?.dataset.col)||undefined;
  if(state.view!=='board'||!state.columns.length)await showView('board');
  if(!state.columns.length)return toast('Add a group to this board first.','error');
  openTaskForm(column??state.columns[0].id);
}
async function deleteTask(id,title){if(!await confirmAction(`Delete “${title}” with its comments and files?`))return;await attempt(async()=>{await api(`/tasks/${id}`,'DELETE');if($('#modal').open)closeModal();await refreshBoard();toast('Task deleted.');});}
async function openTask(id){return attempt(async()=>{
  releaseTaskLocks();
  const task=await api(`/tasks/${id}`);state.taskId=id;let locked='';
  for(const field of ['title','description']){try{await api(`/tasks/${id}/locks`,'POST',{field});state.locks.push(field);}catch{locked='disabled';}}
  showModal(task.title,`${locked?'<div class="alert info">Someone else is editing this task, so its name and description are read-only for now.</div>':''}
  <form id="detailForm" class="form">${taskFields(task,locked)}<div class="modal-footer"><button type="button" class="btn btn-danger left" data-cmd="dialog.delete" id="deleteTask">Delete task</button><button type="button" class="btn btn-secondary" data-close>Close</button><button class="btn btn-primary" type="submit">Save task</button></div></form>
  <div class="detail-section"><h3>Checklist</h3><div id="checklistRows"></div><form id="checklistForm" class="inline-add"><input name="text" placeholder="Add a checklist item" aria-label="New checklist item" required><button class="btn btn-secondary" type="submit">Add</button></form></div>
  <div class="detail-section"><h3>Comments</h3><div id="commentRows"></div><form id="commentForm" class="inline-add"><input name="message" placeholder="Write a comment" aria-label="New comment" required maxlength="4000"><button class="btn btn-secondary" type="submit">Send</button></form></div>
  <div class="detail-section"><h3>Files</h3><div id="fileRows"></div><form id="taskFileForm" class="inline-add"><input type="file" name="file" aria-label="File to attach" required><button class="btn btn-secondary" type="submit">Upload</button></form><p class="fine-print">Up to 20 MB each. Only people in this workspace can open them.</p></div>
  <div class="detail-section"><h3>History</h3><div id="taskHistory"></div></div>`);
  $('#deleteTask').onclick=()=>deleteTask(id,task.title);
  onSubmit('#detailForm',async f=>{const body={...taskBody(f),version:task.version};if(locked){delete body.title;delete body.description;}await api(`/tasks/${id}`,'PATCH',body);state.focusTask=id;closeModal();await refreshBoard();toast('Task saved.');});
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
  $('#checklistRows').innerHTML=items.map(i=>`<label class="checklist-row ${i.completed?'done':''}"><input type="checkbox" data-check="${i.id}" ${i.completed?'checked':''}><span>${escapeHtml(i.text)}</span></label>`).join('');
  $$('[data-check]').forEach(c=>c.onchange=()=>attempt(async()=>{await api(`/checklist/${c.dataset.check}`,'PATCH',{completed:c.checked});c.closest('label').classList.toggle('done',c.checked);}));
  $('#commentRows').innerHTML=comments.map(c=>`<div class="comment-row"><b>${escapeHtml(c.authorName)}</b><small>${new Date(c.createdAt).toLocaleString()}</small><p>${escapeHtml(c.message)}</p></div>`).join('');
  $('#fileRows').innerHTML=files.map(f=>`<a class="attachment-link" href="/api/files/task/${f.id}">${icon('download')}${escapeHtml(f.originalName)} (${(f.size/1048576).toFixed(1)} MB)</a>`).join('');
  $('#taskHistory').innerHTML=renderLifecycle(lifecycle);decorateShortcuts($('#taskHistory'));
}
function releaseTaskLocks(){
  clearInterval(state.lockRenewal);state.lockRenewal=null;
  const id=state.taskId;if(id)state.locks.forEach(field=>api(`/tasks/${id}/locks/${field}`,'DELETE').catch(()=>{}));
  state.locks=[];state.taskId=null;
}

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
$('#historyBoard').onchange=updateLogDownloads;
const historyIcon=action=>icon({TASK_CREATED:'plus',TASK_UPDATED:'edit',TASK_MOVED:'move',TASK_REORDERED:'move',TASK_DELETED:'trash',BOARD_DELETED:'trash',COLUMN_DELETED:'trash',COMMENT_ADDED:'comment',RECURRING_TASK_CREATED:'repeat',ATTACHMENT_ADDED:'download'}[action]||(action.startsWith('CHECKLIST')?'check':'board'));
const historyItem=(e,extra='')=>`<article class="history-item" ${extra?'data-row tabindex="0"':''}>${historyIcon(e.action)}<div class="history-copy"><b>${escapeHtml(e.actorName)}</b> ${escapeHtml(e.description)}${renderChanges(e.changes)}<div><small>${new Date(e.createdAt).toLocaleString()}</small></div></div>${extra}</article>`;
async function loadHistory(){return attempt(async()=>{
  const picker=$('#historyBoard'),chosen=picker.value;picker.innerHTML='<option value="">All boards</option>'+state.boards.map(b=>option(b.id,b.name,String(b.id)===chosen)).join('');updateLogDownloads();
  const items=await api('/history');
  $('#historyTimeline').innerHTML=items.map(e=>historyItem(e,e.taskId?`<button class="text-link" data-primary data-task-history="${e.taskId}">Task history</button>`:'')).join('')||empty('No activity yet. Changes to tasks and comments will appear here.');
  $$('[data-task-history]').forEach(b=>b.onclick=()=>attempt(async()=>{const l=await api(`/tasks/${b.dataset.taskHistory}/history`);showModal(l.title||'Deleted task',renderLifecycle(l));}));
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
  $('#memberRows').innerHTML=state.members.map(m=>`<tr data-row tabindex="0"><td><div class="person-cell">${avatar(m.name,m.avatarColor)}<span><b>${escapeHtml(m.name)}</b><small>${escapeHtml([m.jobTitle,m.email].filter(Boolean).join(', '))}</small></span></div></td><td><span class="chip">${titleCase(escapeHtml(m.role))}</span></td><td>${new Date(m.joinedAt).toLocaleDateString()}</td><td>${m.role==='OWNER'||!isAdmin()?'':`<button class="text-link" data-primary data-member-role="${m.id}">Change role</button> <button class="text-link danger" data-danger data-remove-member="${m.id}">Remove</button>`}</td></tr>`).join('');
  const member=id=>state.members.find(m=>m.id===Number(id));
  $$('[data-member-role]').forEach(b=>b.onclick=()=>{const m=member(b.dataset.memberRole);formModal(`Change role for ${m.name}`,`<label>Role<select name="role" autofocus>${roleOptions(m.role)}</select></label>`,'Save role',async f=>{await api(`/members/${m.id}`,'PATCH',f);toast('Role updated.');return loadMembers;});});
  $$('[data-remove-member]').forEach(b=>b.onclick=async()=>{const m=member(b.dataset.removeMember);if(await confirmAction(`Remove ${m.name} from this workspace?`,'Remove'))attempt(async()=>{await api(`/members/${m.id}`,'DELETE');await loadMembers();toast('Person removed.');});});
});}
const roleOptions=chosen=>['MEMBER','MANAGER','ADMIN'].map(r=>option(r,titleCase(r),r===chosen)).join('');
function openMemberForm(){formModal('Add a person',`<div class="form-two"><label>Full name<input name="name" required minlength="2" autofocus></label><label>Role<select name="role">${roleOptions('MEMBER')}</select></label></div><label>Email address<input name="email" type="email" required></label><label>First password<input name="password" type="password" minlength="10" required autocomplete="new-password"><small>At least 10 characters. Share it with them privately; they can change it from their profile.</small></label>`,'Add person',async f=>{await api('/members','POST',f);toast('Person added.');return()=>showView('team');});}

// ---- Billing, support
const money=paise=>'₹'+(paise/100).toFixed(2);
async function loadBilling(){return attempt(async()=>{
  const [b,payments]=await Promise.all([api('/billing'),api('/billing/payments')]);const trial=b.status==='TRIAL';
  $('#billingStatus').textContent=b.hasAccess?(trial?'Trial':'Active'):'Access paused';$('#billingPlan').textContent=trial?'30-day trial':titleCase(b.plan)+' plan';
  $('#billingDetails').textContent=trial?`Your trial ends on ${new Date(b.trialEndsAt).toLocaleDateString()}. Choose a plan to keep editing after that.`:b.paidThrough?'Paid until '+new Date(b.paidThrough).toLocaleDateString()+'.':'';
  $('#billingDays').textContent=trial?b.daysRemaining:'';$('#billingDaysLabel').textContent=trial?'days left':'';
  $('#paymentHistoryRows').innerHTML=payments.length?`<div class="table-scroll"><table class="data-table"><thead><tr><th>Plan</th><th>Amount</th><th>Status</th><th>Date</th></tr></thead><tbody>${payments.map(p=>`<tr><td>${titleCase(escapeHtml(p.plan))}</td><td>${money(p.amountPaise)}</td><td>${titleCase(escapeHtml(p.status))}</td><td>${new Date(p.createdAt).toLocaleDateString()}</td></tr>`).join('')}</tbody></table></div>`:empty('No payments yet.');
});}
async function checkout(plan){return attempt(async()=>{
  const order=await api('/billing/checkout','POST',{plan});
  await new Promise((ok,fail)=>{const s=document.createElement('script');s.src='https://checkout.razorpay.com/v1/checkout.js';s.onload=ok;s.onerror=()=>fail(new Error('Could not load Razorpay checkout. Check your connection.'));document.head.append(s);});
  new Razorpay({key:order.keyId,amount:order.amount,currency:order.currency,name:order.name,description:order.description,order_id:order.orderId,theme:{color:'#0d6b5f'},modal:{ondismiss:()=>toast('Checkout closed.','error')},
    handler:r=>attempt(async()=>{await api('/billing/verify','POST',{orderId:r.razorpay_order_id,paymentId:r.razorpay_payment_id,signature:r.razorpay_signature});toast('Payment verified. Your plan is active.');await loadBilling();})}).open();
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
async function loadPlatform(){return attempt(async()=>{
  const [p,payments,workspaces,users]=await Promise.all(['overview','payments','workspaces','users'].map(x=>api('/platform/'+x)));
  $('#platformUsers').textContent=p.users;$('#platformWorkspaces').textContent=p.workspaces;$('#platformTrials').textContent=p.trials;$('#platformTickets').textContent=p.openTickets;
  const day=d=>new Date(d).toLocaleDateString(),none=(n,t)=>`<tr><td colspan="${n}" class="table-empty">${t}</td></tr>`;
  $('#platformWorkspaceRows').innerHTML=workspaces.map(w=>`<tr><td><b>${escapeHtml(w.name)}</b><br><small>#${w.id}</small></td><td>${escapeHtml(w.ownerName)}<br><small>${escapeHtml(w.ownerEmail)}</small></td><td>${titleCase(escapeHtml(w.plan))}</td><td><span class="chip ${w.hasAccess?'good':''}">${titleCase(escapeHtml(w.status))}${w.hasAccess?'':', no access'}</span></td><td>${day(w.trialEndsAt)}</td></tr>`).join('')||none(5,'No workspaces.');
  $('#platformUserRows').innerHTML=users.map(u=>`<tr data-row tabindex="0"><td><b>${escapeHtml(u.name)}</b><br><small>${escapeHtml(u.email)}</small></td><td>${titleCase(escapeHtml(u.platformRole))}</td><td>${day(u.createdAt)}</td><td><span class="chip ${u.enabled?'good':''}">${u.enabled?'Enabled':'Disabled'}</span></td><td>${u.platformRole==='PLATFORM_OWNER'?'Protected':`<button class="text-link" data-primary data-user-enabled="${u.id}" data-enabled="${u.enabled}">${u.enabled?'Disable':'Enable'}</button>`}</td></tr>`).join('')||none(5,'No accounts.');
  $('#platformPaymentRows').innerHTML=payments.map(r=>`<tr data-row tabindex="0"><td>#${r.workspaceId}</td><td>${titleCase(escapeHtml(r.plan))}</td><td>${money(r.amountPaise)}</td><td><span class="chip">${titleCase(escapeHtml(r.status))}</span></td><td>${day(r.createdAt)}</td><td>${r.status==='PAID'?`<button class="text-link danger" data-primary data-refund="${r.id}">Refund</button>`:''}</td></tr>`).join('')||none(6,'No payments.');
  $$('[data-user-enabled]').forEach(b=>b.onclick=async()=>{const on=b.dataset.enabled!=='true',word=on?'Enable':'Disable';if(await confirmAction(`${word} this account?`,word))attempt(async()=>{await api(`/platform/users/${b.dataset.userEnabled}`,'PATCH',{enabled:on});await loadPlatform();toast(`Account ${on?'enabled':'disabled'}.`);});});
  $$('[data-refund]').forEach(b=>b.onclick=async()=>{if(await confirmAction('Send a full refund for this payment through Razorpay? The workspace plan will be suspended.','Refund'))attempt(async()=>{await api(`/platform/payments/${b.dataset.refund}/refund`,'POST',{});await loadPlatform();toast('Refund accepted by Razorpay.');});});
});}

// ---- Live updates
function setupRealtime(){
  const show=(text,on)=>{$('#liveStatus').innerHTML=`<i></i> ${text}`;$('#liveStatus').classList.toggle('on',!!on);};
  if(!window.SockJS||!window.Stomp)return show('Offline');
  const sock=new SockJS('/ws');state.stomp=Stomp.over(sock);state.stomp.debug=()=>{};
  const lost=()=>show('Offline');
  state.stomp.connect({},()=>{show('Live',true);
    state.workspaceSubscription=state.stomp.subscribe(`/topic/workspaces/${state.me.workspace.id}`,async()=>{await loadBoards();if(['board','overview'].includes(state.view))VIEWS[state.view]();});
    subscribeBoard();},lost);
}
function subscribeBoard(){
  if(!state.stomp?.connected||!state.boardId||state.subscription?.board===state.boardId)return;
  state.subscription?.unsubscribe();
  state.subscription=state.stomp.subscribe(`/topic/boards/${state.boardId}`,()=>{if(['board','overview'].includes(state.view))VIEWS[state.view]();setTimeout(loadNotifications,1500);});
  state.subscription.board=state.boardId;
}

// ---- Shell
$('#menuToggle').onclick=()=>{$('#sidebar').classList.add('open');$('#mobileScrim').classList.add('show');};
$('#closeSidebar').onclick=$('#mobileScrim').onclick=closeSidebar;
function toggleTheme(){const next=document.documentElement.dataset.theme==='dark'?'light':'dark';document.documentElement.dataset.theme=next;localStorage.setItem('forgeboard-theme',next);}
document.addEventListener('DOMContentLoaded',bootstrap);
