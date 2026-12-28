/* Profile page: details, sign-in methods, two-factor authentication and email choices. */
const AVATAR_COLORS=['#09544a','#2a5a9c','#5b4a9e','#93386b','#a63d2f','#8a5a0b','#4d6b2a','#3f4d5a'];
const EMAILS=[['ASSIGNED','Tasks assigned to you',''],['COMMENTS','Comments','On tasks you created, own or commented on'],['UPDATES','Task changes','Edits, moves, files and completion'],['REMINDERS','Due date reminders','The day before a task is due']];

async function loadProfile(){return attempt(async()=>{
  const me=state.me=await api('/me');showIdentity();
  $('#profileHeading').textContent=me.name;
  $('#profileSummary').textContent=[me.jobTitle,roleName(me.role)+' at '+me.workspace.name,'joined '+new Date(me.createdAt).toLocaleDateString(undefined,{month:'long',year:'numeric'})].filter(Boolean).join(', ');
  $('#removePhoto').classList.toggle('hidden',!me.photo);$('#setPhoto').textContent=me.photo?'Change photo':'Add photo';
  const form=$('#profileForm');for(const key of ['name','jobTitle','phone','location','bio'])form.elements[key].value=me[key];
  $('#profileEmail').value=me.email;
  const colors=AVATAR_COLORS.includes(me.avatarColor)||!me.avatarColor?AVATAR_COLORS:[me.avatarColor,...AVATAR_COLORS];
  $('#avatarColors').innerHTML=colors.map((c,i)=>`<label><input type="radio" name="avatarColor" value="${escapeHtml(c)}" aria-label="Colour ${i+1}" ${c===me.avatarColor?'checked':''}><span style="background:${escapeHtml(c)}"></span></label>`).join('');
  renderSecurity(me);
  $('#emailNote').textContent=me.emailConfigured?'Security messages are always sent.':'Email isn’t set up on this server yet, so nothing is sent. These still appear under notifications.';
  $('#emailRows').innerHTML=EMAILS.map(([key,label,hint])=>`<label class="setting"><span class="row-main"><b>${label}</b>${hint?`<small>${hint}</small>`:''}</span><input type="checkbox" data-email="${key}" ${me.emails[key]?'checked':''}></label>`).join('');
  $$('[data-email]').forEach(box=>box.onchange=()=>attempt(async()=>{try{state.me=await api('/me','PATCH',{emails:{[box.dataset.email]:box.checked}});}catch(e){box.checked=!box.checked;throw e;}toast(box.checked?'Emails turned on.':'Emails turned off.');}));
});}
function renderSecurity(me){
  const row=(title,text,actions)=>`<div class="setting"><div class="row-main"><b>${title}</b><small>${text}</small></div><div class="setting-actions">${actions}</div></div>`;
  const button=(cmd,label)=>`<button class="btn btn-secondary btn-small" data-cmd="${cmd}">${label}</button>`;
  $('#securityRows').innerHTML=
    row('Password',me.hasPassword?'Changing it signs out your other devices.':'You sign in with Google, so there is no password.',me.hasPassword?button('profile.password','Change'):'')
    +row('Two-factor authentication',me.twoFactor?`On. ${me.recoveryCodesLeft} recovery codes left.`:'Ask for a code from your phone when you sign in.',me.twoFactor?button('profile.codes','New codes')+button('profile.twoFactor','Turn off'):button('profile.twoFactor','Turn on'))
    +row('Google',me.googleConnected?'Connected. You can sign in with Google.':me.googleAvailable?`Connect the Google account for ${escapeHtml(me.email)}.`:'Google sign-in isn’t set up on this server yet.',me.googleConnected?(me.hasPassword?button('profile.google','Disconnect'):''):me.googleAvailable?button('profile.google','Connect'):'');
  decorateShortcuts($('#securityRows'));
}
async function photoChanged(text){await Promise.all([loadMembers(),loadProfile()]);toast(text);}
$('#setPhoto').onclick=()=>choosePicture('/me/photo',()=>photoChanged('Photo saved.'));
$('#removePhoto').onclick=()=>attempt(async()=>{await api('/me/photo','DELETE');await photoChanged('Photo removed.');});
onSubmit('#profileForm',async f=>{state.me=await api('/me','PATCH',f);await Promise.all([loadMembers(),loadProfile()]);toast('Profile saved.');});

const passwordField=autofocus=>state.me.hasPassword?`<label>Your password<input type="password" name="password" required autocomplete="current-password" ${autofocus?'autofocus':''}></label>`:'';
const codeField=(autofocus,hint='')=>`<label>Code from your app<input class="code-input" name="code" required autocomplete="one-time-code" spellcheck="false" maxlength="20" ${autofocus?'autofocus':''}>${hint?`<small>${hint}</small>`:''}</label>`;
function changePassword(){
  formModal('Change password','<label>Current password<input name="currentPassword" type="password" required autofocus autocomplete="current-password"></label><label>New password<input name="newPassword" type="password" minlength="10" required autocomplete="new-password"><small>At least 10 characters</small></label>','Change password',async f=>{toast((await api('/me/password','POST',f)).message);});
}
function toggleTwoFactor(){
  if(state.me.twoFactor)return formModal('Turn off two-factor authentication',`<p>Your account will be protected by your usual sign-in only.</p>${passwordField(true)}${codeField(!state.me.hasPassword,'A recovery code works too.')}`,'Turn off',async f=>{toast((await api('/me/two-factor/disable','POST',f)).message);return loadProfile;});
  if(!state.me.hasPassword)return attempt(()=>startTwoFactor({}));
  formModal('Turn on two-factor authentication',`<p>You need an authenticator app on your phone, such as Google Authenticator, Microsoft Authenticator or 1Password.</p>${passwordField(true)}`,'Continue',async f=>()=>attempt(()=>startTwoFactor(f)));
}
async function startTwoFactor(password){
  const setup=await api('/me/two-factor/setup','POST',password);
  formModal('Scan this with your app',`<div class="setup"><div class="qr">${setup.qr}</div><ol><li>Open your authenticator app and add an account.</li><li>Scan the code, or type this key:<br><code>${escapeHtml(setup.secret.match(/.{1,4}/g).join(' '))}</code></li><li>Enter the 6-digit code the app shows.</li></ol></div>${codeField(true)}`,'Turn on',async f=>{const r=await api('/me/two-factor/enable','POST',f);return async()=>{await loadProfile();showRecoveryCodes(r.recoveryCodes);};});
}
function newRecoveryCodes(){formModal('Create new recovery codes',`<p>Your old codes will stop working.</p>${passwordField(true)}${codeField(!state.me.hasPassword)}`,'Create codes',async f=>{const r=await api('/me/two-factor/recovery-codes','POST',f);return async()=>{await loadProfile();showRecoveryCodes(r.recoveryCodes);};});}
function showRecoveryCodes(codes){
  const text='ForgeBoard recovery codes for '+state.me.email+'\n\n'+codes.join('\n')+'\n';
  showModal('Save your recovery codes',`<p>Two-factor authentication is on. If you lose your phone, each of these codes signs you in once. They are shown only now, so keep them somewhere safe.</p><div class="codes">${codes.map(c=>`<span>${c}</span>`).join('')}</div><div class="modal-footer"><a class="btn btn-secondary" data-cmd="dialog.log" download="forgeboard-recovery-codes.txt" href="data:text/plain;charset=utf-8,${encodeURIComponent(text)}">${icon('download')}Download</a><button class="btn btn-primary" data-close autofocus>I saved them</button></div>`);
}
async function toggleGoogle(){
  if(!state.me.googleConnected){location.href='/oauth2/authorization/google';return;}
  if(await confirmAction('Disconnect Google? You will sign in with your email and password.','Disconnect'))attempt(async()=>{toast((await api('/me/google','DELETE')).message);await loadProfile();});
}
