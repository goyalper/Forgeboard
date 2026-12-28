/*
 * Every action in the app is listed here once. The list drives the key handler, the buttons with data-cmd,
 * the hints on those buttons, the command palette and the shortcut guide, so they cannot disagree.
 *
 * scope: 'app' works anywhere, 'dialog' only inside a dialog, anything else only in the view of that name.
 */
const isMac=/Mac|iPhone|iPad/.test(navigator.platform);
const click=selector=>()=>$(selector)?.click();
const boardItem=()=>document.activeElement?.closest?.('#view-board [data-task]');
const COMMANDS=[
  ['palette','mod+k','Search or run a command','Anywhere','app',openPalette],
  ['task.new','n','New task','Anywhere','app',newTask,canEditTasks],
  ['undo','mod+z','Undo your last task change','Anywhere','app',undo],
  ['redo','mod+y','Redo','Anywhere','app',redo],
  ['board.new','shift+b','New board','Anywhere','app',openBoardForm,canSetUpBoards],
  ['member.new','shift+p','Add a person','Anywhere','app',openMemberForm,canEditTasks],
  ['ticket.new','shift+u','New support request','Anywhere','app',openTicketForm],
  ['notifications','i','Notifications','Anywhere','app',openNotifications],
  ['theme','d','Switch light or dark','Anywhere','app',toggleTheme],
  ['help','?','Keyboard shortcuts','Anywhere','app',showShortcutHelp],
  ['logout','shift+q','Sign out','Anywhere','app',()=>$('#logoutForm').requestSubmit()],
  ...[['overview','o','Overview'],['board','b','Boards'],['calendar','c','Calendar'],['history','h','Activity'],['analytics','a','Analytics'],['team','p','People'],['company','k','Company profile'],['billing','l','Plans and billing'],['support','u','Help and support'],['profile','m','Your profile']].map(([v,k,l])=>['go.'+v,k,l,'Go to','app',()=>showView(v),()=>!['billing','company'].includes(v)||isAdmin()]),
  ['go.platform','w','Platform console','Go to','app',()=>showView('platform'),()=>!!$('#view-platform')],
  ['plan.new','1','New plan','Platform console','platform',()=>openPlanForm(),()=>!!$('#view-platform')],
  ['task.open','enter','Open the selected task','Board','board',()=>onTask(t=>openTask(t.id))],
  ['task.up','shift+arrowup','Move task up','Board','board',()=>nudgeTask(0,-1)],
  ['task.down','shift+arrowdown','Move task down','Board','board',()=>nudgeTask(0,1)],
  ['task.left','shift+arrowleft','Move task to the previous group','Board','board',()=>nudgeTask(-1,0)],
  ['task.right','shift+arrowright','Move task to the next group','Board','board',()=>nudgeTask(1,0)],
  ['task.delete','delete','Delete the selected task','Board','board',()=>onTask(t=>deleteTask(t.id,t.title)),canEditTasks],
  ['board.filter','f','Filter tasks','Board','board',()=>$('#boardSearch').focus()],
  ['board.layout','v','Switch board or list','Board','board',()=>setBoardView(state.boardView==='list'?'kanban':'list')],
  ['board.prev','[','Previous board','Board','board',()=>stepBoard(-1)],
  ['board.next',']','Next board','Board','board',()=>stepBoard(1)],
  ['board.several','s','Show several boards together','Board','board',chooseBoards],
  ['board.edit','e','Edit board','Board','board',editBoard,canSetUpBoards],
  ['board.delete','shift+delete','Delete board','Board','board',deleteBoard,canSetUpBoards],
  ['group.new','shift+g','Add group','Board','board',openGroupForm,canManageGroups],
  ['group.edit','g','Edit or delete the selected group','Board','board',()=>onGroup(openColumnMenu),canManageGroups],
  ['group.left','{','Move group left','Board','board',()=>onGroup(id=>shiftGroup(id,-1)),canManageGroups],
  ['group.right','}','Move group right','Board','board',()=>onGroup(id=>shiftGroup(id,1)),canManageGroups],
  ['calendar.prev','arrowleft','Previous month','Calendar','calendar',()=>moveCalendar(-1)],
  ['calendar.next','arrowright','Next month','Calendar','calendar',()=>moveCalendar(1)],
  ['calendar.today','t','This month','Calendar','calendar',()=>moveCalendar(0)],
  ['history.refresh','r','Refresh activity','Activity','history',loadHistory],
  ['history.board','f','Filter activity by board','Activity','history',()=>$('#historyBoard').focus()],
  ['history.tasks','shift+t','Download log by task','Activity','history',click('#download-task-logs')],
  ['history.groups','shift+c','Download log by group','Activity','history',click('#download-column-logs')],
  ['billing.first','1','Choose the first plan','Plans and billing','billing',()=>$$('[data-plan]')[0]?.click()],
  ['billing.second','2','Choose the second plan','Plans and billing','billing',()=>$$('[data-plan]')[1]?.click()],
  ['profile.edit','1','Edit profile details','Your profile','profile',()=>$('#profileForm [name=name]').focus()],
  ['profile.password','2','Change password','Your profile','profile',changePassword,()=>state.me?.hasPassword],
  ['profile.twoFactor','3','Two-factor authentication on or off','Your profile','profile',toggleTwoFactor],
  ['profile.codes','4','New recovery codes','Your profile','profile',newRecoveryCodes,()=>state.me?.twoFactor],
  ['profile.google','5','Connect or disconnect Google','Your profile','profile',toggleGoogle,()=>state.me?.googleConnected?state.me.hasPassword:state.me?.googleAvailable],
  ['profile.emails','6','Choose emails','Your profile','profile',()=>$('[data-email]').focus()],
  ['form.save','mod+enter','Save or send','Forms and dialogs','form',()=>{const near=document.activeElement?.closest?.('form');(near||$('#modal form'))?.requestSubmit();}],
  ['dialog.checklist','alt+l','Add a subtask','Forms and dialogs','dialog',()=>$('#checklistForm input')?.focus()],
  ['dialog.comment','alt+c','Write a comment','Forms and dialogs','dialog',()=>$('#commentForm input')?.focus()],
  ['dialog.file','alt+u','Choose a file','Forms and dialogs','dialog',click('#modal input[type=file]')],
  ['dialog.log','alt+j','Download the log or codes','Forms and dialogs','dialog',click('#modal a[data-cmd="dialog.log"]')],
  ['dialog.delete','alt+delete','Delete this task or group','Forms and dialogs','dialog',click('#deleteTask,#deleteColumn')],
  ['dialog.readAll','alt+a','Mark all notifications read','Forms and dialogs','dialog',()=>$('#modal [data-cmd="dialog.readAll"]')&&readAllNotifications()],
].map(([id,keys,label,group,scope,run,when])=>({id,keys,label,group,scope,run,when:when||(()=>true)}));
const ROW_HELP=[['↑ ↓','Move between items'],['E','Main action, such as change role'],['Delete','Second action, such as remove or mark read']];
const command=id=>COMMANDS.find(c=>c.id===id);

const KEY_NAMES={mod:isMac?'⌘':'Ctrl',alt:isMac?'⌥':'Alt',shift:'Shift',enter:'Enter',delete:'Del',arrowup:'↑',arrowdown:'↓',arrowleft:'←',arrowright:'→'};
const keyLabel=keys=>keys.split('+').map(k=>KEY_NAMES[k]||k.toUpperCase()).join(' ');
/** Turns a key press into the same text the list uses. Alt changes the typed character, so there the key itself counts. */
function pressed(e){
  const key=e.altKey&&/^Key[A-Z]$/.test(e.code)?e.code[3].toLowerCase():e.key.toLowerCase();
  return [(e.ctrlKey||e.metaKey)&&'mod',e.altKey&&'alt',e.shiftKey&&/^([a-z]|.{2,})$/.test(key)&&'shift',key].filter(Boolean).join('+');
}

document.addEventListener('keydown',e=>{
  if(e.isComposing||$('#confirm').open||$('#palette').open)return;
  const dialog=$('#modal').open,keys=pressed(e)==='mod+shift+z'?'mod+y':pressed(e);
  const field=e.target.closest('input:not([type=checkbox],[type=radio],[type=file]),textarea,select,[contenteditable]');
  if(keys==='escape'&&field&&!dialog){field.blur();return;}
  // On a Mac, Option types characters, so it stays free while writing.
  if(field&&!(e.ctrlKey||e.metaKey)&&(!e.altKey||isMac))return;
  // While writing, undo and redo belong to the text.
  if(field&&['mod+z','mod+y'].includes(keys))return;
  const run=COMMANDS.find(c=>c.keys===keys&&c.when()&&(c.scope==='form'||(dialog?c.scope==='dialog':c.scope==='app'||c.scope===state.view)));
  // Enter keeps its normal meaning on buttons and links.
  if(run&&!(run.id==='task.open'&&!boardItem())){e.preventDefault();if(!e.repeat||keys.includes('arrow'))run.run();return;}
  if(!field)moveOrActOnRow(e,keys,dialog);
});
function moveOrActOnRow(e,keys,dialog){
  const root=dialog?$('#modal'):$('.view.active');
  if(!dialog&&state.view==='board'&&state.boardView==='kanban'){if(keys.startsWith('arrow')){e.preventDefault();selectTask(keys.slice(5));}return;}
  const rows=[...root.querySelectorAll('[data-row]')],row=document.activeElement?.closest?.('[data-row]'),at=rows.indexOf(row);
  if((keys==='arrowdown'||keys==='arrowup')&&rows.length){e.preventDefault();rows[at<0?0:Math.max(0,Math.min(rows.length-1,at+(keys==='arrowdown'?1:-1)))].focus();}
  const action=row&&(keys==='e'?row.querySelector('[data-primary]'):keys==='delete'?row.querySelector('[data-danger]'):null);
  if(action){e.preventDefault();action.click();}
}

// ---- Board selection
function onTask(action){const t=state.tasks.find(x=>x.id===Number(boardItem()?.dataset.task));if(t)action(t);else toast('Select a task with the arrow keys first.','error');}
function onGroup(action){const id=Number(document.activeElement?.closest?.('.column')?.dataset.col)||boardColumns(state.boardId)[0]?.id;if(id)action(id);}
function shiftGroup(id,by){state.focusTask=boardItem()?.dataset.task??null;moveColumn(id,boardColumns(state.columns.find(c=>c.id===id)?.boardId).findIndex(c=>c.id===id)+by);}
/** With several boards on screen this steps through those; otherwise it switches board. */
function stepBoard(by){
  const ids=severalBoards()?state.boardIds:state.boards.map(b=>b.id),n=ids.length;if(n<2)return;
  const id=ids[(ids.indexOf(state.boardId)+by+n)%n];
  if(severalBoards())revealBoard(id);else{state.boardId=id;refreshBoard();}
}
function selectTask(direction){
  const columns=$$('.column').map(c=>[...c.querySelectorAll('.task-card')]),card=boardItem();
  let x=columns.findIndex(c=>c.includes(card));
  if(x<0)return columns.find(c=>c.length)?.[0].focus();
  let y=columns[x].indexOf(card);
  if(direction==='up'||direction==='down')y+=direction==='down'?1:-1;
  else{const step=direction==='right'?1:-1;do x+=step;while(columns[x]&&!columns[x].length);}
  if(columns[x])columns[x][Math.max(0,Math.min(columns[x].length-1,y))]?.focus();
}
function nudgeTask(dx,dy){onTask(t=>{
  const columns=boardColumns(t.boardId),column=columns[columns.findIndex(c=>c.id===t.columnId)+dx];if(!column)return;
  const rows=columnTasks(state.tasks,column.id),position=dx?rows.length:rows.findIndex(r=>r.id===t.id)+dy;
  if(!dx&&(position<0||position>=rows.length))return;
  state.focusTask=t.id;moveTask(t.id,column.id,position);
});}

// ---- Buttons
function decorateShortcuts(root){
  root.querySelectorAll('[data-cmd]').forEach(el=>{
    const c=command(el.dataset.cmd);if(!c||el.dataset.ready)return;el.dataset.ready='1';
    el.title=`${c.label} (${keyLabel(c.keys)})`;el.setAttribute('aria-keyshortcuts',c.keys.replace('mod',isMac?'Meta':'Control'));
    if('noHint' in el.dataset)el.setAttribute('aria-label',c.label);
    else el.insertAdjacentHTML('beforeend',`<kbd class="hint" aria-hidden="true">${keyLabel(c.keys)}</kbd>`);
  });
  root.querySelectorAll('.form [type=submit]').forEach(b=>{b.title=`${b.textContent.trim()} (${keyLabel('mod+enter')})`;});
}
document.addEventListener('click',e=>{const el=e.target.closest('[data-cmd]');if(el&&el.tagName!=='A'&&command(el.dataset.cmd)?.scope!=='dialog')command(el.dataset.cmd).run();else if(el?.dataset.cmd==='dialog.readAll')readAllNotifications();});
decorateShortcuts(document);

// ---- Guide
function showShortcutHelp(){
  const line=(keys,label)=>`<div><span>${label}</span><kbd>${escapeHtml(keys)}</kbd></div>`;
  const groups=[...new Set(COMMANDS.map(c=>c.group))].map(g=>{
    const rows=COMMANDS.filter(c=>c.group===g&&!['go.platform','go.billing','go.company','plan.new'].includes(c.id)||c.group===g&&c.when()).map(c=>line(keyLabel(c.keys),c.label));
    if(g==='Board')rows.unshift(line('← ↑ ↓ →','Select a task'));
    if(g==='Forms and dialogs')rows.push(line('Esc','Close, or leave a field'));
    return `<section><h3>${g}</h3>${rows.join('')}</section>`;});
  groups.push(`<section><h3>Lists</h3>${ROW_HELP.map(([k,l])=>line(k,l)).join('')}</section>`);
  showModal('Keyboard shortcuts',`<div class="shortcut-groups">${groups.join('')}</div><p class="fine-print">Single-key shortcuts pause while you type in a field.</p>`);
}

// ---- Command palette
let paletteItems=[],paletteAt=0,paletteQuery=0,paletteTimer;
function openPalette(){$('#paletteInput').value='';renderPalette([]);$('#palette').showModal();$('#paletteInput').focus();}
function renderPalette(tasks){
  const q=$('#paletteInput').value.trim().toLowerCase(),match=text=>q.split(/\s+/).every(word=>text.toLowerCase().includes(word));
  const commands=COMMANDS.filter(c=>c.id!=='palette'&&(c.scope==='app'||c.scope===state.view)&&c.when()&&match(c.group+' '+c.label));
  const boards=q?state.boards.filter(b=>match(b.name)):[];
  paletteItems=[
    ...tasks.map(t=>({group:'Tasks',label:t.title,note:t.board,run:()=>attempt(()=>openTaskAnywhere(t.id,t.boardId))})),
    ...boards.map(b=>({group:'Boards',label:b.name,run:()=>openBoard(b.id)})),
    ...commands.map(c=>({group:'Commands',label:c.label,keys:keyLabel(c.keys),run:c.run}))];
  let group='';
  $('#paletteList').innerHTML=paletteItems.map((it,i)=>`${it.group!==group?`<div class="palette-group" role="presentation">${group=it.group}</div>`:''}<div class="palette-item" role="option" id="palette-${i}" data-at="${i}"><span>${escapeHtml(it.label)}</span>${it.note?`<small>${escapeHtml(it.note)}</small>`:''}${it.keys?`<kbd class="hint">${escapeHtml(it.keys)}</kbd>`:''}</div>`).join('')||empty('Nothing matches.');
  highlight(0);
}
function highlight(at){
  paletteAt=Math.max(0,Math.min(paletteItems.length-1,at));
  $$('.palette-item').forEach((el,i)=>{el.setAttribute('aria-selected',i===paletteAt);if(i===paletteAt)el.scrollIntoView({block:'nearest'});});
  $('#paletteInput').setAttribute('aria-activedescendant','palette-'+paletteAt);
}
function runPalette(at){const item=paletteItems[at];$('#palette').close();item?.run();}
$('#paletteInput').oninput=()=>{
  const q=$('#paletteInput').value.trim(),mine=++paletteQuery;renderPalette([]);clearTimeout(paletteTimer);
  if(q.length>1)paletteTimer=setTimeout(()=>attempt(async()=>{const tasks=await api('/search?q='+encodeURIComponent(q));if(mine===paletteQuery&&tasks.length)renderPalette(tasks);}),180);
};
$('#palette').addEventListener('keydown',e=>{
  if(e.key==='ArrowDown'||e.key==='ArrowUp'){e.preventDefault();highlight(paletteAt+(e.key==='ArrowDown'?1:-1));}
  else if(e.key==='Enter'){e.preventDefault();runPalette(paletteAt);}
  else if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='k'){e.preventDefault();$('#palette').close();}
});
$('#palette').addEventListener('click',e=>{const item=e.target.closest('[data-at]');if(item)runPalette(Number(item.dataset.at));else if(e.target===$('#palette'))$('#palette').close();});
