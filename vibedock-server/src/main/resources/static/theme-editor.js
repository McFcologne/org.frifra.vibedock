/* Theme drafts stay in this page until an explicit save/export. No package content is executed. */
(() => {
  const root=document.querySelector('#theme-editor');if(!root)return;
  const $=id=>root.querySelector('#'+id), form=$('te-form'),controls=$('te-controls');
  const csrf=document.querySelector('meta[name="csrf-token"]').content,csrfHeader=document.querySelector('meta[name="csrf-header"]').content;
  const artworkSources=new WeakMap(),tints=new WeakMap();
  let rememberedContributor='',contributorEntries=[];
  let openedState;
  let draft,originalIcons=new Map(),dirty=false,timer,revision=0,previewRequest,previewURL,busy=false;
  const el=(tag,text,cls)=>{const n=document.createElement(tag);if(text)n.textContent=text;if(cls)n.className=cls;return n;};
  const label=(text,input)=>{const l=el('label',text);l.append(input);return l;};
  const names={modern:'Modern',terminal:'Terminal',mac:'Classic Mac',windows:'Classic Windows',fluent:'Windows 11',macos:'macOS',console:'Starship console',lcd:'Handheld LCD',blueprint:'Blueprint',neon:'Neon',print:'Newsprint',mission:'Mission Control',departure:'Departure Board',nordic:'Nordic',hifi:'Hi-Fi',solarized:'Solarized',quest:'Pixel Quest',bauhaus:'Bauhaus',ink:'E-Ink',industrial:'Industrial',porcelain:'Porcelain',github:'GitHub',code:'VS Code',shell:'Shell',diff:'Git Diff',debug:'Debugger',rect:'Rectangle',ellipse:'Ellipse',line:'Line',gradient:'Gradient',grid:'Grid'};
  const option=(value,text)=>{const n=el('option',text);n.value=value;return n;};
  const fail=message=>{$('te-error').textContent=message||'';$('te-error').hidden=!message;};
  async function response(url,body,signal){
    const r=await fetch(url,{method:body===undefined?'GET':'POST',credentials:'same-origin',signal,
      headers:body===undefined?{}:{'Content-Type':'application/json',[csrfHeader]:csrf},body:body===undefined?undefined:JSON.stringify(body)});
    if(!r.ok){const info=await r.json().catch(()=>({}));throw new Error(info.error||'Theme action failed ('+r.status+').');}return r;
  }
  function changed(){if(busy)return;dirty=true;$('te-reset').disabled=false;revision++;$('te-saved').textContent='Unsaved changes';schedule();}
  function schedule(){
    clearTimeout(timer);previewRequest?.abort();$('te-image').hidden=true;$('te-status').textContent='Updating preview…';
    timer=setTimeout(preview,350);
  }
  async function preview(){
    if(!draft||!form.checkValidity()){$('te-status').textContent='Complete the highlighted fields to preview.';return;}
    const current=revision,controller=new AbortController();previewRequest=controller;
    try{
      const r=await response('/internal/theme-editor/preview.png?display='+encodeURIComponent($('te-display').value),draft,controller.signal);
      const blob=await r.blob();if(current!==revision||controller.signal.aborted)return;
      if(previewURL)URL.revokeObjectURL(previewURL);previewURL=URL.createObjectURL(blob);$('te-image').src=previewURL;$('te-image').hidden=false;
      $('te-status').textContent='Current draft · device renderer';fail('');
    }catch(e){if(e.name!=='AbortError'&&current===revision){$('te-status').textContent='Preview unavailable';fail(e.message);}}
  }
  function color(value){return value?.startsWith('@')?draft.drawing.palette[value.slice(1)]||'#000000':value||'#000000';}
  function optionalColor(property,prefix){
    const exists=draft.drawing[property]!==undefined;$('te-'+prefix+'-mode').value=exists?'custom':'auto';
    $('te-'+prefix).hidden=!exists;$('te-'+prefix).value=color(draft.drawing[property]);
  }
  function bars(){
    const fixed=['terminal','lcd','blueprint','print'].includes(draft.drawing.preset);
    $('te-bar-mode').disabled=fixed;$('te-bar').disabled=fixed;
    $('te-bar-note').textContent=fixed?'This style draws palette-based or text bars.':'';
  }
  function input(value,change,type='text'){
    const n=document.createElement('input');n.type=type;n.value=value;n.addEventListener('input',()=>{change(type==='number'?Number(n.value):n.value);changed();});return n;
  }
  function select(values,value,change){const n=document.createElement('select');values.forEach(v=>n.append(option(v,names[v]||v)));n.value=value;n.addEventListener('change',()=>change(n.value));return n;}
  function number(value,low,high,change,step='1'){const n=input(value,change,'number');n.min=low;n.max=high;n.step=step;n.required=true;return n;}
  function check(value,change){const n=document.createElement('input');n.type='checkbox';n.checked=value;n.addEventListener('change',()=>{change(n.checked);changed();});return n;}
  function button(text,action){const n=el('button',text,'secondary');n.type='button';n.addEventListener('click',action);return n;}
  function layers(){
    const container=$('te-layers');container.replaceChildren();
    for(const area of ['background','band']){
      const section=el('div',null,'te-layer');section.append(el('h4',area==='background'?'Whole image':'Each usage band'));
      const shapes=draft.drawing.layers?.[area]||[];
      shapes.forEach((shape,index)=>{
        const row=el('div',null,'te-shape'),head=el('div',null,'te-actions');head.append(el('strong',(index+1)+'. '+(names[shape.op]||shape.op)));
        const move=step=>{const other=index+step;[shapes[index],shapes[other]]=[shapes[other],shapes[index]];layers();changed();};
        const up=button('↑',()=>move(-1)),down=button('↓',()=>move(1));up.disabled=index===0;down.disabled=index===shapes.length-1;
        up.setAttribute('aria-label','Move decoration up');down.setAttribute('aria-label','Move decoration down');
        head.append(up,down,button('Remove decoration',()=>{shapes.splice(index,1);layers();changed();}));row.append(head);
        const fields=el('div',null,'te-fields');
        for(const key of ['x','y','width','height']){
          const value=shape[key],length=typeof value==='number'?{relative:0,pixels:value}:value;
          const pair=el('div',null,'te-length');
          const update=(part,v)=>{shape[key]={relative:length.relative,pixels:length.pixels,[part]:v};length[part]=v;};
          pair.append(label(key+' %',number(length.relative*100,-400,400,v=>update('relative',v/100),'any')),
            label(key+' px',number(length.pixels,-4096,4096,v=>update('pixels',v),'any')));fields.append(pair);
        }
        fields.append(label('Color',input(color(shape.color),v=>shape.color=v,'color')),
          label('Opacity',number(shape.opacity??1,0,1,v=>shape.opacity=v,'0.05')));
        if(['rect','ellipse'].includes(shape.op))fields.append(label('Filled',check(shape.fill??true,v=>shape.fill=v)));
        if(shape.op==='rect')fields.append(label('Corner radius',number(shape.radius??0,0,128,v=>shape.radius=v)));
        if(shape.op==='grid')fields.append(label('Grid spacing',number(shape.step??8,1,128,v=>shape.step=v)));
        if(shape.op==='gradient')fields.append(label('To color',input(color(shape.to),v=>shape.to=v,'color')),label('Vertical',check(shape.vertical??true,v=>shape.vertical=v)));
        row.append(fields);section.append(row);
      });
      const add=select(['rect','ellipse','line','gradient','grid'],'rect',()=>{});add.setAttribute('aria-label','New '+area+' decoration');
      const tools=el('div',null,'te-actions');tools.append(add,button('Add decoration',()=>{
        draft.drawing.layers??={};draft.drawing.layers[area]??=[];const list=draft.drawing.layers[area];
        if(list.length>=32){fail('At most 32 decorations per layer.');return;}
        const shape={op:add.value,x:0,y:0,width:{relative:1,pixels:0},height:{relative:1,pixels:0},color:'@track',opacity:0.2};
        if(shape.op==='rect'){shape.fill=false;shape.radius=8;}if(shape.op==='gradient')shape.to='@background';
        list.push(shape);layers();changed();
      }));section.append(tools);container.append(section);
    }
  }
  async function upload(file,existing){
    if(!file||busy)return;busy=true;controls.disabled=true;
    try{
      const ext=file.name.toLowerCase().endsWith('.svg')?'.svg':file.name.toLowerCase().endsWith('.png')?'.png':null;
      if(!ext||file.size>128*1024)throw new Error('Choose a PNG or safe SVG of at most 128 KiB.');
      const response=await fetch('/internal/theme-editor/icon?format='+ext.slice(1),{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/octet-stream',[csrfHeader]:csrf},body:file});
      const converted=await response.json();if(!response.ok)throw new Error(converted.error||'Could not prepare the icon.');
      const data=converted.data;
      $('te-upload-status').textContent=converted.vector?'SVG cleaned; vector format retained'+(converted.removed?' · '+converted.removed+' unsupported items removed. Check the preview; details may have changed.':'. Check the preview.'):'PNG validated.';
      if(existing){existing.file='uploaded.'+ext.slice(1);existing.data=data;existing.author='';existing.license='';existing.label=file.name.replace(/\.[^.]+$/,'').slice(0,80);artworkSources.set(existing,Promise.resolve(converted));tints.delete(existing);}
      else{
        if(draft.icons.length>=32)throw new Error('A theme can have at most 32 icons.');
        let id='icon',n=1;while(draft.icons.some(i=>i.id===id))id='icon-'+n++;
        const icon={id,label:file.name.slice(0,80),file:'uploaded.'+ext.slice(1),data,author:'',license:''};draft.icons.push(icon);artworkSources.set(icon,Promise.resolve(converted));
      }
      busy=false;icons();changed();
    }catch(e){fail(e.message||'Could not read icon.');}finally{busy=false;controls.disabled=false;}
  }
  function artworkSource(icon){
    if(!artworkSources.has(icon)){
      const original=originalIcons.get(icon.file);
      artworkSources.set(icon,(async()=>{
        if(icon.data){const r=await fetch('/internal/theme-editor/icon?format='+(icon.file.endsWith('.svg')?'svg':'png'),{method:'POST',credentials:'same-origin',headers:{[csrfHeader]:csrf},body:Uint8Array.from(atob(icon.data),c=>c.charCodeAt(0))});const info=await r.json();if(!r.ok)throw new Error(info.error||'Could not inspect artwork.');return info;}
        return (await response('/internal/themes/'+encodeURIComponent(draft.sourceId)+'/editor-icons/'+encodeURIComponent(original))).json();
      })());
    }
    return artworkSources.get(icon);
  }
  function colorControls(row,icon){
    const vector=icon.file.endsWith('.svg'),format=vector?'svg':'png';
    const group=el('div'),toggle=document.createElement('input'),picker=document.createElement('input'),note=el('small','Checking artwork colors…');
    toggle.type='checkbox';toggle.disabled=true;picker.type='color';picker.hidden=!vector;picker.disabled=vector;picker.setAttribute('aria-label',vector?'SVG color':'PNG main color');
    const choice=label(vector?'Use a uniform SVG color':'Override main color',toggle),colorLine=el('div',null,'te-color-choice'),value=el('code');
    colorLine.hidden=!vector;colorLine.append(picker,value);group.append(choice,colorLine,note);row.append(group);
    artworkSource(icon).then(info=>{
      if(!row.isConnected)return;const tint=tints.get(icon);toggle.disabled=!info.canRecolor;toggle.checked=!!tint?.enabled;
      picker.value=tint?.enabled?tint.color:info.color||'#000000';picker.hidden=!vector&&!toggle.checked;picker.disabled=vector&&!toggle.checked;colorLine.hidden=picker.hidden;value.textContent=picker.value;
      note.textContent=vector?'Replaces all painted fills and strokes with one color. Opacity and unpainted areas stay intact. Uncheck to restore this editing session’s source colors.':info.canRecolor?'Single-color PNG. Transparency is preserved.':'Only single-color PNGs with transparency support a color override.';
    }).catch(e=>{note.textContent=e.message;});
    async function apply(){
      if(busy)return;busy=true;controls.disabled=true;
      try{
        const source=await artworkSource(icon);let data=source.data;
        if(toggle.checked){
          const r=await fetch('/internal/theme-editor/icon?format='+format+'&color='+encodeURIComponent(picker.value),{method:'POST',credentials:'same-origin',headers:{[csrfHeader]:csrf},body:Uint8Array.from(atob(source.data),c=>c.charCodeAt(0))});
          const info=await r.json();if(!r.ok)throw new Error(info.error||'Could not recolor artwork.');data=info.data;
        }
        icon.data=data;tints.set(icon,{enabled:toggle.checked,color:picker.value});busy=false;icons();changed();
      }catch(e){fail(e.message);}finally{busy=false;controls.disabled=false;}
    }
    toggle.addEventListener('change',apply);picker.addEventListener('change',apply);
  }
  function icons(){
    const list=$('te-icons');list.replaceChildren();
    const chosen=draft.icons.find(i=>i.id===draft.defaultIcon)||draft.icons[0];
    const extra=el('details'),extraList=el('div');extra.append(el('summary','Additional catalog icons ('+(draft.icons.length-1)+')'),
      el('p','Optional alternatives for the icon catalog. These are not displayed together with the default.','meta'),extraList);
    for(const icon of [chosen,...draft.icons.filter(i=>i!==chosen)]){
      const row=el('div',null,'te-icon'),fields=el('div',null,'te-fields');
      const id=input(icon.id,value=>{if(draft.defaultIcon===icon.id)draft.defaultIcon=value;icon.id=value;});id.pattern='[a-z][a-z0-9._\\-]{0,79}';id.maxLength=80;id.required=true;
      const name=input(icon.label,value=>icon.label=value);name.maxLength=80;name.required=true;
      const use=document.createElement('input');use.type='radio';use.name='default-icon';use.checked=draft.defaultIcon===icon.id;
      use.addEventListener('change',()=>{draft.defaultIcon=icon.id;icons();changed();});fields.append(label('Icon ID',id),label('Label',name));row.append(label('Theme default',use));
      row.prepend(el('h4',icon===chosen?'Default theme icon':'Catalog alternative'));row.append(el('p',icon.label));
      const creator=input(icon.author||'',value=>icon.author=value);creator.maxLength=160;creator.readOnly=originalIcons.has(icon.file)&&['Twemoji contributors','VibeDock contributors'].includes(icon.author);creator.title=creator.readOnly?'Source attribution stays with this artwork. Replace the file to enter a new creator.':'';(creator.readOnly?fields:row).append(label('Creator',creator));
      if(!creator.readOnly){const remember=button('Remember creator',async()=>{try{await rememberContributor(creator.value);$('te-upload-status').textContent='Contributor remembered for future uploads.';}catch(e){fail(e.message);}});row.append(remember);}
      const license=input(icon.license||'',value=>icon.license=value);license.maxLength=160;license.readOnly=creator.readOnly;fields.append(label('Icon license (optional)',license));
      const original=originalIcons.get(icon.file);
      if(!icon.data&&original){const image=document.createElement('img');image.src='/internal/themes/'+encodeURIComponent(draft.sourceId)+'/icons/'+encodeURIComponent(original)+'.png';image.alt=icon.label;image.width=56;image.height=56;row.append(image);}
      if(icon.data){const image=document.createElement('img');image.src='data:image/'+(icon.file.endsWith('.svg')?'svg+xml':'png')+';base64,'+icon.data;image.alt=icon.label;image.width=56;image.height=56;row.append(image);}
      const advanced=el('details');advanced.append(el('summary','Artwork details and credits'),fields);row.append(advanced);
      const tools=el('div',null,'te-actions'),replace=document.createElement('input');replace.type='file';replace.accept='.png,.svg';replace.hidden=true;replace.setAttribute('aria-label','Replace '+icon.label);
      replace.addEventListener('change',()=>upload(replace.files[0],icon));
      const remove=button('Remove icon',()=>{draft.icons.splice(draft.icons.indexOf(icon),1);if(draft.defaultIcon===icon.id)draft.defaultIcon=draft.icons[0].id;icons();changed();});remove.disabled=draft.icons.length===1;
      const replaceButton=label('Replace artwork',replace);replaceButton.className='button secondary';tools.append(replaceButton,remove);row.append(tools);advanced.append(el('p',icon.data?'New artwork · validated in preview':'Artwork: '+icon.file,'meta'));
      const sample=row.querySelector('img');if(sample)row.prepend(sample);colorControls(row,icon);(icon===chosen?list:extraList).append(row);
    }
    extra.open=draft.icons.some(i=>i!==chosen&&i.data);list.append(extra);
  }
  function windowControls(){
    const defaults=openedState.windows[draft.drawing.preset],section=$('te-window-section');section.hidden=!defaults;
    $('te-window-fields').replaceChildren();$('te-window-extra').replaceChildren();if(!defaults)return;
    const values={...defaults,...draft.drawing.window};
    if(!draft.drawing.window){if(draft.drawing.preset==='windows')values.titleText='#ffffff';if(draft.drawing.preset==='mac')values.titleText='#000000';}
    const set=(key,value)=>{draft.drawing.version=2;draft.drawing.window={...values,[key]:value};values[key]=value;};
    const labels={surface:'Window surface',titleBar:'Title bar',titleText:'Window title text',border:'Window border',controls:'Window controls',highlight:'Edge highlight',edgeLight:'Raised edge',edgeDark:'Recessed edge',shadow:'Shadow color'};
    for(const [key,title] of Object.entries(labels)){
      if(['highlight','edgeLight','edgeDark'].includes(key)&&draft.drawing.preset!=='windows')continue;
      if(key==='shadow'&&draft.drawing.preset==='windows')continue;
      const field=input(color(values[key]),v=>set(key,v),'color');field.id='te-window-'+key;
      $( ['surface','titleBar','titleText','border','controls'].includes(key)?'te-window-fields':'te-window-extra').append(label(key==='controls'&&['mac','macos'].includes(draft.drawing.preset)?'Battery indicator':title,field));
    }
    if(['fluent','macos'].includes(draft.drawing.preset)){
      $('te-window-fields').append(label('Corner radius',number(values.radius,0,24,v=>set('radius',v),'1')));
    }
    if(draft.drawing.preset!=='windows')$('te-window-extra').append(label('Shadow opacity',number(values.shadowAlpha,0,255,v=>set('shadowAlpha',v),'1')));
  }
  async function open(id,copy=false){
    controls.disabled=true;const [state,preference]=await Promise.all([response('/internal/themes/'+encodeURIComponent(id)+'/editor?copy='+copy).then(r=>r.json()),response('/internal/theme-editor/contributor').then(r=>r.json())]);
    rememberedContributor=preference.name;contributorNote();openedState=structuredClone(state);showDraft(state);
  }
  function showDraft(state,keepIcons=false){
    const oldIcons=keepIcons?draft.icons:null,oldMap=originalIcons;
    draft=structuredClone(state.draft);const id=draft.sourceId;
    if(keepIcons){draft.icons=oldIcons;originalIcons=oldMap;}else originalIcons=new Map(draft.icons.filter(i=>!i.data).map(i=>[i.file,i.id]));
    for(const key of ['name','id','version','author','license'])$('te-'+key).value=draft[key];
    $('te-preset').replaceChildren(...state.presets.map(v=>option(v,names[v]||v)));$('te-preset').value=draft.drawing.preset;
    $('te-font').value=draft.drawing.font;
    $('te-palette').replaceChildren();$('te-secondary-palette').replaceChildren();for(const [key,value] of Object.entries(draft.drawing.palette)){
      const control=input(value,v=>{draft.drawing.palette[key]=v;windowControls();},'color');control.id='te-color-'+key;$( ['background','text'].includes(key)||key==='title'&&!state.windows[draft.drawing.preset]?'te-palette':'te-secondary-palette').append(label(key[0].toUpperCase()+key.slice(1),control));
    }
    $('te-display').replaceChildren(...state.displays.map(d=>option(d.id,d.label)));
    $('te-source').textContent=state.builtin?'Customize a protected template. Save creates your own copy.':'Edit your installed theme. Save publishes a new version.';
    for(const [prop,prefix] of [['footerBackground','footer'],['barColor','bar']])optionalColor(prop,prefix);
    $('te-reset-template').replaceChildren(option('','Choose a built-in template'),...state.templates.map(t=>option(t.id,t.name)));$('te-restore-template').disabled=true;
    layers();icons();bars();windowControls();controls.disabled=false;dirty=false;$('te-reset').disabled=true;revision++;schedule();
  }
  $('te-reset').addEventListener('click',()=>{if(!openedState||busy)return;clearTimeout(timer);previewRequest?.abort();fail('');showDraft(openedState);$('te-saved').textContent='Unsaved changes discarded.';});
  $('te-reset-template').addEventListener('change',()=>{$('te-restore-template').disabled=!$('te-reset-template').value;});
  $('te-restore-template').addEventListener('click',async()=>{
    if(busy||!$('te-reset-template').value)return;busy=true;controls.disabled=true;
    try{
      const template=await response('/internal/themes/'+encodeURIComponent($('te-reset-template').value)+'/editor').then(r=>r.json());
      const kept=draft;kept.drawing=structuredClone(template.draft.drawing);
      showDraft({...openedState,draft:kept},true);busy=false;changed();$('te-saved').textContent='Appearance restored from '+template.draft.sourceId+'. Save to apply.';
    }catch(e){fail(e.message);}finally{busy=false;controls.disabled=false;}
  });
  for(const key of ['name','id','version','author','license'])$('te-'+key).addEventListener('input',()=>{draft[key]=$('te-'+key).value;changed();});
  $('te-font').addEventListener('change',()=>{draft.drawing.font=$('te-font').value;changed();});
  $('te-preset').addEventListener('change',()=>{
    draft.drawing.preset=$('te-preset').value;
    if(openedState.windows[draft.drawing.preset]){draft.drawing.version=2;draft.drawing.window=structuredClone(openedState.windows[draft.drawing.preset]);}
    else{delete draft.drawing.window;draft.drawing.version=1;}
    if(['terminal','lcd','blueprint','print'].includes(draft.drawing.preset)){delete draft.drawing.barColor;optionalColor('barColor','bar');}
    bars();windowControls();changed();
  });
  for(const [prop,prefix] of [['footerBackground','footer'],['barColor','bar']]){
    $('te-'+prefix+'-mode').addEventListener('change',()=>{if($('te-'+prefix+'-mode').value==='auto')delete draft.drawing[prop];else{draft.drawing[prop]=$('te-'+prefix).value;if(prop==='barColor'&&['mac','windows'].includes(draft.drawing.preset))draft.drawing.version=2;}optionalColor(prop,prefix);changed();});
    $('te-'+prefix).addEventListener('input',()=>{draft.drawing[prop]=$('te-'+prefix).value;changed();});
  }
  $('te-display').addEventListener('change',()=>{revision++;schedule();});
  $('te-icon-add').addEventListener('change',async()=>{await upload($('te-icon-add').files[0]);$('te-icon-add').value='';});
  function contributorNote(){
    $('te-contributor-note').hidden=!rememberedContributor;$('te-forget-contributor').hidden=!rememberedContributor;
    $('te-contributor-note').textContent=rememberedContributor?'Saved contributor suggestion: '+rememberedContributor:'';
  }
  async function rememberContributor(name){
    if(!name.trim())throw new Error('Enter a contributor name first.');
    const saved=await(await response('/internal/theme-editor/contributor',{name})).json();rememberedContributor=saved.name;contributorNote();
  }
  $('te-forget-contributor').addEventListener('click',async()=>{
    try{await response('/internal/theme-editor/contributor',{name:''});rememberedContributor='';contributorNote();}catch(e){fail(e.message);}
  });
  async function resolveContributors(){
    const missing=draft.icons.filter(icon=>!icon.author?.trim());if(!missing.length)return true;
    const dialog=$('te-contributor-dialog');if(dialog.open)return false;
    contributorEntries=missing.map(icon=>{
      const field=document.createElement('input');field.maxLength=160;field.required=true;field.value=rememberedContributor;
      return {icon,field};
    });
    $('te-contributor-fields').replaceChildren(...contributorEntries.map(({icon,field})=>label(icon.label+' · creator',field)));
    $('te-contributor-remember').checked=false;$('te-contributor-default-label').hidden=true;$('te-contributor-default').required=false;
    $('te-contributor-default').value=rememberedContributor;$('te-contributor-error').hidden=true;
    const result=new Promise(resolve=>dialog.addEventListener('close',()=>resolve(dialog.returnValue==='continue'),{once:true}));
    dialog.returnValue='';dialog.showModal();contributorEntries[0].field.focus();return result;
  }
  $('te-contributor-remember').addEventListener('change',()=>{
    const enabled=$('te-contributor-remember').checked;$('te-contributor-default-label').hidden=!enabled;$('te-contributor-default').required=enabled;
    if(enabled)$('te-contributor-default').value=contributorEntries[0]?.field.value||rememberedContributor;
  });
  $('te-contributor-dialog').addEventListener('cancel',event=>{if($('te-contributor-continue').disabled)event.preventDefault();});
  $('te-contributor-cancel').addEventListener('click',()=>$('te-contributor-dialog').close('cancel'));
  $('te-contributor-form').addEventListener('submit',async event=>{
    event.preventDefault();if(!$('te-contributor-form').reportValidity())return;
    const submit=$('te-contributor-continue');if(submit.disabled)return;submit.disabled=true;$('te-contributor-cancel').disabled=true;
    try{
      if($('te-contributor-remember').checked)await rememberContributor($('te-contributor-default').value);
      for(const {icon,field} of contributorEntries)icon.author=field.value.trim();
      icons();changed();$('te-contributor-dialog').close('continue');
    }catch(e){$('te-contributor-error').textContent=e.message;$('te-contributor-error').hidden=false;}finally{submit.disabled=false;$('te-contributor-cancel').disabled=false;}
  });
  async function perform(save){
    if(busy||!form.reportValidity()||!await resolveContributors())return;busy=true;clearTimeout(timer);previewRequest?.abort();revision++;controls.disabled=true;fail('');
    try{
      const result=await response('/internal/theme-editor/'+(save?'save':'export?agent='+$('te-agent').checked),draft);
      if(save){
        const installed=await result.json();dirty=false;
        history.replaceState(null,'','/internal/themes/'+encodeURIComponent(installed.id)+'/edit');
        await open(installed.id);$('te-saved').textContent=installed.name+' v'+installed.version+' saved. Available in All themes.';
      }else{
        const url=URL.createObjectURL(await result.blob()),a=document.createElement('a');a.href=url;a.download=draft.id+'.vibetheme';document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),1000);
        $('te-saved').textContent='Draft exported. Installation unchanged.';schedule();
      }
    }catch(e){fail(e.message);}finally{busy=false;controls.disabled=!draft;}
  }
  form.addEventListener('submit',e=>{e.preventDefault();perform(true);});$('te-export').addEventListener('click',()=>perform(false));
  window.addEventListener('beforeunload',e=>{if(dirty){e.preventDefault();e.returnValue='';}});
  const id=new URLSearchParams(location.search).get('theme');if(!id){fail('Choose a theme first.');return;}open(id,new URLSearchParams(location.search).get('copy')==='true').catch(e=>fail(e.message));
})();
