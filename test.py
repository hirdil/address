"""Run only on a test instance. Creates two disabled test accounts."""
import json, os, secrets, getpass
from urllib.request import Request, urlopen
from urllib.error import HTTPError

base = 'http://127.0.0.1:' + os.getenv('PORT','8080')
with urlopen(base, timeout=5) as response:
    assert b'id="root"' in response.read()

def call(method, path, data=None, token='', cookie='', expected=200):
    headers={'Content-Type':'application/json','X-Client':'addressbook'}
    if token: headers['Authorization']='Bearer '+token
    if cookie: headers['Cookie']=cookie
    req=Request(base+'/api/'+path,json.dumps(data).encode() if data else None,headers,method=method)
    try:
        response=urlopen(req,timeout=10)
    except HTTPError as error:
        response=error
    with response:
        assert response.status==expected,(method,path,response.status,expected)
        raw=response.read()
        return (json.loads(raw) if raw and expected<300 else {},response.headers.get('Set-Cookie','').split(';')[0])

def login(name,password):
    info,cookie=call('POST','auth/login',dict(username=name,password=password))
    return info['token'],cookie

call('GET','addresses',expected=401)
call('POST','auth/login',dict(username='admin',password=secrets.token_hex(16)),expected=401)
admin,first=login('admin',os.getenv('ADMIN_PASSWORD') or getpass.getpass())
new,cookie=call('POST','auth/refresh',cookie=first)
call('POST','auth/refresh',cookie=first,expected=401)
call('GET','addresses',token=admin,expected=401)
admin=new['token']
item=dict(name='Test User',zip='02108',city='Boston',street='1 Sample Street',kind='Permanent')
call('POST','addresses',dict(item,zip='!!!'),admin,expected=400)
accounts=[]
path=None
try:
    tokens={}
    for role in ['USER','VIEWER']:
        account=dict(username='test_'+secrets.token_hex(4),password=secrets.token_hex(16),role=role,enabled=True)
        call('POST','users',account,admin)
        accounts.append(account)
        token,_=login(account['username'],account['password'])
        tokens[role]=token
        call('GET','users',token=token,expected=403)
        call('GET','addresses',token=token)
    user,viewer=tokens['USER'],tokens['VIEWER']
    call('POST','addresses',item,viewer,expected=403)
    created,_=call('POST','addresses',item,user,expected=201)
    path='addresses/'+str(created['id'])
    assert created in call('GET','addresses?q=test',token=viewer)[0]
    call('PUT',path,item,viewer,expected=403)
    call('PUT',path,dict(item,kind='Temporary'),user)
    assert call('GET',path,token=viewer)[0]['kind']=='Temporary'
    for token in [viewer,user]:
        call('DELETE',path,token=token,expected=403)
finally:
    if path: call('DELETE',path,token=admin,expected=204)
    for account in accounts:
        call('PUT','users/'+account['username'],dict(account,enabled=False,password=''),admin)
call('GET','addresses',token=user,expected=401)
call('POST','auth/logout',cookie=cookie)
call('GET','addresses',token=admin,expected=401)
print('OK')
