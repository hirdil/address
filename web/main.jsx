import React,{useEffect,useState,useRef} from 'react'
import {createRoot} from 'react-dom/client'
import {MapPinHouse, Search, Plus, Pencil, Trash2, X, Building2, House, Trees, MapPin, ChevronLeft, ChevronRight} from 'lucide-react'
import './style.css'

const endpoint='/api/addresses'
const kinds=['Permanent','Temporary']
const fields=[['name','Full name',120],['zip','Postal code',20],['city','City or town',100],['street','Street, house number, floor and unit',180]]

function Editor({item,close,refresh}){
  const dialog=useRef()
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const deleting=item.deleting
  const title=deleting?'Delete address':item.id?'Edit address':'Add address'
  useEffect(()=>{dialog.current.showModal()},[])
  async function submit(e){
    e.preventDefault()
    const data=Object.fromEntries([...new FormData(e.target)].map(([k,v])=>[k,v.trim()]))
    setBusy(true)
    try{
      const response=await api(endpoint+(item.id?'/'+item.id:''),{
        method:deleting?'DELETE':item.id?'PUT':'POST',
        headers:{'Content-Type':'application/json'},
        body:deleting?undefined:JSON.stringify(data)
      })
      if(!response.ok) throw Error(response.status===400?'Check the form fields.':response.status===404?'This address no longer exists.':'')
      refresh()
      close()
    }catch(err){
      setError(err.name==='Error' && err.message || 'Something went wrong. Please try again.')
      setBusy(false)
    }
  }
  return <dialog ref={dialog} onCancel={e=>busy?e.preventDefault():close()} aria-label={title}>
    <form onSubmit={submit}>
      <div className="row"><h2>{title}</h2><button disabled={busy} type="button" aria-label="Close" onClick={close}><X/></button></div>
      {deleting?<p>Permanently delete this address for {item.name}?<br/>{item.street}, {item.city} {item.zip}</p>:
        <div className="grid">{fields.map(([key,label,max])=><label key={key}>{label}
          <input required name={key} maxLength={max} defaultValue={item[key]} pattern={key==='zip'?'[A-Za-z0-9][A-Za-z0-9 \\-]{0,19}':'.*\\S.*'}/>
        </label>)}
        <label>Address type<select name="kind" defaultValue={item.kind}>{kinds.map(k=><option key={k}>{k}</option>)}</select></label></div>}
      {error && <p role="alert">{error}</p>}
      <footer><button disabled={busy} type="button" onClick={close}>Cancel</button><button disabled={busy} className={deleting?'danger':'primary'}>{deleting?'Delete':'Save'}</button></footer>
    </form>
  </dialog>
}

function App({user,logout}){
  const [accounts,setAccounts]=useState(false)
  const admin=user.role==="ADMIN"
  const write=user.role!=="VIEWER"
  const [items,setItems]=useState([])
  const [status,setStatus]=useState('loading')
  const [version,setVersion]=useState(0)
  const [query,setQuery]=useState('')
  const [kind,setKind]=useState('')
  const [page,setPage]=useState(0)
  const [editor,setEditor]=useState(null)
  function reset(){setPage(0);setQuery('');setKind('')}
  function refresh(){reset();setVersion(v=>v+1)}
  useEffect(()=>{
    let current=true
    setStatus('loading')
    api(endpoint).then(r=>{if(!r.ok)throw Error();return r.json()})
      .then(data=>{if(current){setItems(data);setStatus('ready')}})
      .catch(()=>{if(current)setStatus('error')})
    return ()=>{current=false}
  },[version])
  const filtered=items.filter(a=>(!kind||kind===a.kind)&&
    [a.name,a.zip,a.city,a.street].join(' ').toLowerCase().includes(query.trim().toLowerCase()))
  const add=()=>setEditor({})
  return <>
    <header><div className="wrap"><span className="logo"><MapPinHouse size={26}/></span>Address Book<nav><span>{user.username} · {user.role}</span>{admin&&<button onClick={()=>setAccounts(!accounts)}>{accounts?"Addresses":"Users"}</button>}<button onClick={logout}>Sign out</button></nav></div></header>{accounts?<Users user={user} logout={logout}/>:
    <main className="wrap">
      <div className="row heading"><h1>Addresses <small>{items.length}</small></h1>
      {write&&<button className="primary" onClick={add}><Plus/>Add address</button>}</div>
      <section>
        <div className="tools">
          <div className="search"><Search/><input type="search" aria-label="Search" placeholder="Search by name or address…" value={query} onChange={e=>{setQuery(e.target.value);setPage(0)}}/></div>
          <select aria-label="Filter by type" value={kind} onChange={e=>{setKind(e.target.value);setPage(0)}}><option value="">All types</option>{kinds.map(k=><option key={k}>{k}</option>)}</select>
        </div>
        <div className="entry labels"><span>Name</span><span>Address</span><span>Type</span>{write&&<span>Actions</span>}</div>
        {status!=='ready'?<div className="empty">{status==='loading'?'Loading…':<>Could not load addresses.<button onClick={refresh}>Retry</button></>}</div>:
        !filtered.length?<div className="empty">
          <div className="art"><Trees size={42}/><House size={58}/><Building2 size={78}/><MapPin size={35}/></div>
          <h2>{items.length?'No results':'No addresses yet'}</h2>
          <p>{items.length?'Try a different search or filter.':'Saved addresses will appear here.'}</p>
          {(write||items.length>0)&&<button className="outline" onClick={items.length?reset:add}>{items.length?'Clear filters':<><Plus/>Add your first address</>}</button>}
        </div>:<>
          {filtered.slice(page*10,page*10+10).map(a=><div className="entry" key={a.id}>
            <strong>{a.name}</strong><span>{a.street}, {a.city} {a.zip}</span>
            <b className={a.kind===kinds[0]?'permanent':''}>{a.kind}</b>
            <aside>{write&&<button aria-label={'Edit address for '+a.name} onClick={()=>setEditor(a)}><Pencil/></button>}
            {admin&&<button aria-label={'Delete address for '+a.name} onClick={()=>setEditor({...a,deleting:true})}><Trash2/></button>}</aside>
          </div>)}
          <footer>{page*10+1}–{Math.min(page*10+10,filtered.length)} / {filtered.length}
          <button aria-label="Previous page" disabled={!page} onClick={()=>setPage(page-1)}><ChevronLeft/></button>
          <button aria-label="Next page" disabled={(page+1)*10>=filtered.length} onClick={()=>setPage(page+1)}><ChevronRight/></button></footer>
        </>}
      </section>
    </main>}
    {editor&&<Editor item={editor} close={()=>setEditor(null)} refresh={refresh}/>}
  </>
}

let session, renewing
const auth=(path,data)=>fetch('/api/auth/'+path,{
  method:'POST',headers:{'X-Client':'addressbook','Content-Type':'application/json'},
  body:JSON.stringify(data)
})

async function api(url,options={}){
  const current=session
  const send=()=>fetch(url,{...options,headers:{...options.headers,Authorization:'Bearer '+session.token}})
  let result=await send()
  if(result.status!==401)return result
  if(session===current){
    renewing??=auth('refresh').then(async response=>{
      if(session!==current)return
      const next=response.ok?await response.json():null
      if(!next||next.username!==current.username||next.expires!==current.expires){
        window.dispatchEvent(new Event('expired'))
        return
      }
      session=next
    }).finally(()=>{renewing=null})
    await renewing
  }
  if(!session||session.username!==current.username||session.expires!==current.expires)return result
  return send()
}

function Users({user,logout}){
  const [list,setList]=useState([])
  const [edit,setEdit]=useState(null)
  const [message,setMessage]=useState('')
  async function load(){
    try{
      const response=await api('/api/users')
      if(!response.ok)throw Error()
      setList(await response.json())
    }catch{setMessage('Could not load users.')}
  }
  useEffect(()=>{load()},[])
  const locked=edit && [user.username,'admin'].includes(edit.username)
  async function save(e){
    e.preventDefault()
    const form=new FormData(e.target)
    const data={username:edit?.username||form.get('username'),password:form.get('password'),
      role:locked?'ADMIN':form.get('role'),enabled:locked||form.has('enabled')}
    try{
      const response=await api('/api/users'+(edit?'/'+edit.username:''),{
        method:edit?'PUT':'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)})
      if(!response.ok)return setMessage(response.status===409?'Username already taken.':'Check the account details and password length.')
      if(edit?.username===user.username)return logout()
      e.target.reset()
      setEdit(null)
      setMessage('Saved.')
      load()
    }catch{setMessage('Could not save changes.')}
  }
  return <main className="wrap">
    <h1 className="heading">Users</h1>
    <div className="management">
      <section><h2>Accounts</h2>{list.map(a=><button className="account" key={a.username} onClick={()=>{setEdit(a);setMessage('')}}>
        <span>{a.username} · {a.role} {!a.enabled&&' · Disabled'}</span><Pencil/></button>)}</section>
      <section><form key={edit?.username||'new'} onSubmit={save}>
        <h2>{edit?'Edit account':'New account'}</h2>
        <label>Username<input name="username" required pattern="[a-z0-9._\-]{3,40}" title="Use 3–40 lowercase letters, digits, dots, underscores or hyphens" defaultValue={edit?.username} disabled={!!edit}/></label>
        <label>Password {edit&&'(leave blank to keep current password)'}<input type="password" autoComplete="new-password" name="password" minLength={12} required={!edit}/></label>
        <small>At least 12 characters, up to 72 bytes</small>
        <label>Role<select name="role" disabled={locked} defaultValue={edit?.role||'VIEWER'}>{['VIEWER','USER','ADMIN'].map(r=><option key={r}>{r}</option>)}</select></label>
        <label><input type="checkbox" name="enabled" disabled={locked} defaultChecked={edit?.enabled??true}/> Enabled</label>
        {edit&&<p>Saving changes signs this user out.</p>}
        <footer>{edit&&<button type="button" onClick={()=>setEdit(null)}>Cancel</button>}<button className="primary">Save</button></footer>
      </form><div role="status">{message}</div></section>
    </div>
  </main>
}

function Root(){
  const [user,setUser]=useState(null)
  const [message,setMessage]=useState('')
  const [busy,setBusy]=useState(false)
  function clear(){session=null;setUser(null)}
  async function logout(){
    clear()
    setBusy(true)
    try{
      if(!(await auth('logout')).ok)throw Error()
      setMessage('')
    }catch{setMessage('Sign-out could not be confirmed. Close your browser.')}
    finally{setBusy(false)}
  }
  useEffect(()=>{
    if(!user)return
    function expire(){clear();setMessage('Your session expired. Sign in again.')}
    window.addEventListener('expired',expire)
    const timer=setTimeout(expire,Math.max(0,user.expires-Date.now()))
    return ()=>{clearTimeout(timer);window.removeEventListener('expired',expire)}
  },[user])
  async function login(e){
    e.preventDefault()
    setBusy(true)
    try{
      const response=await auth('login',Object.fromEntries(new FormData(e.target)))
      if(!response.ok)return setMessage('Sign-in failed. Check your username and password.')
      session=await response.json()
      setUser(session)
      setMessage('')
    }catch{setMessage('Could not reach the server.')}
    finally{setBusy(false)}
  }
  return user?<App user={user} logout={logout}/>:<main className="login">
    <section><span className="logo"><MapPinHouse/></span><h1>Address Book</h1>
      <p>Sign in to manage residential addresses.</p>
      <form onSubmit={login}>
        <label>Username<input autoComplete="username" required name="username"/></label>
        <label>Password<input autoComplete="current-password" type="password" required name="password"/></label>
        {message&&<p role="alert">{message}</p>}
        <button disabled={busy} className="primary">Sign in</button>
      </form>
    </section>
  </main>
}
createRoot(document.getElementById('root')).render(<Root/>)
