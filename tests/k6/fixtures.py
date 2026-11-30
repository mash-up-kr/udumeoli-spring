#!/usr/bin/env python3
"""Development-only fixture provisioning through application APIs. Never prints tokens."""
import argparse, base64, hashlib, hmac, json, os, time, uuid, urllib.request, zlib, struct
from pathlib import Path

BASE = 'https://dev-pinnned.duckdns.org'
def png_chunk(kind, data):
    return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
PNG = b'\x89PNG\r\n\x1a\n'+png_chunk(b'IHDR',struct.pack('>IIBBBBB',32,32,8,2,0,0,0))+png_chunk(b'IDAT',zlib.compress((b'\0'+b'\x55\xaa\xcc'*32)*32))+png_chunk(b'IEND',b'')

def request(path, payload, token=None):
    headers = {'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request(BASE+path, data=json.dumps(payload).encode(), headers=headers)
    with urllib.request.urlopen(req, timeout=20) as response: return json.load(response)

def gql(token, query, variables=None):
    data=request('/graphql', {'query':query,'variables':variables or {}}, token)
    if data.get('errors'): raise RuntimeError(json.dumps(data['errors']))
    return data['data']

def signup_token(secret, subject):
    def b64(value): return base64.urlsafe_b64encode(value).rstrip(b'=').decode()
    header=b64(b'{"alg":"HS256"}')
    now=int(time.time())
    claims=b64(json.dumps({'iss':'udumeoli','sub':subject,'iat':now,'exp':now+600,'jti':str(uuid.uuid4()),'token_type':'SIGNUP','provider':'kakao'}).encode())
    body=header+'.'+claims
    return body+'.'+b64(hmac.new(hashlib.sha256(secret.encode()).digest(),body.encode(),hashlib.sha256).digest())

def save(path, data):
    path.parent.mkdir(parents=True,exist_ok=True)
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_TRUNC,0o600)
    with os.fdopen(fd,'w') as output: json.dump(data,output)

def prepare(path, count, trips):
    if path.exists():
        old=json.loads(path.read_text())
        if old.get('baseUrl')!=BASE or any(not u.get('deleted') for u in old.get('users',[])):
            raise RuntimeError('Cleanup existing fixtures or choose a new manifest path')
        path.unlink()
    secret=os.environ['K6_SIGNUP_SECRET']
    result={'baseUrl':BASE,'runId':str(uuid.uuid4()),'users':[]}
    save(path,result)
    for i in range(count):
        login=request('/api/auth/signup',{'signupToken':signup_token(secret,'k6-'+result['runId']+'-'+str(i)),'nickname':'k6'+str(i).zfill(4),'profileImage':1})
        u={'token':login['accessToken']}
        result['users'].append(u);save(path,result)
        if i==0:
            regions=gql(u['token'],'query {regions {regionCode}}')['regions']
            region_codes=[r['regionCode'] for r in regions if len(r['regionCode'])==5][:trips]
            if len(region_codes)!=trips: raise RuntimeError('Not enough region fixtures')
        if i%5==0:
            group=u
            party=gql(u['token'],'mutation($n:String!){createParty(name:$n){id inviteCode}}',{'n':'k6-'+result['runId'][:8]+'-'+str(i)})['createParty']
            group.update(partyId=party['id'],inviteCode=party['inviteCode'],ownerToken=u['token'],regionCode=region_codes[0])
            target=gql(u['token'],'mutation {createImageUploadUrl(input:{contentType:"image/png"}){imageId uploadUrl encryptionHeaders{key value}}}')['createImageUploadUrl']
            headers={h['key']:h['value'] for h in target['encryptionHeaders']};headers['Content-Type']='image/png'
            with urllib.request.urlopen(urllib.request.Request(target['uploadUrl'],data=PNG,headers=headers,method='PUT'),timeout=20) as response: response.read()
            group['imageId']=target['imageId'];group['tripIds']=[]
            for code in region_codes:
                trip=gql(u['token'],'mutation($x:CreateTripInput!){createTrip(input:$x){id}}',{'x':{'partyId':group['partyId'],'regionCode':code,'keyword':'PHOTO','image':{'imageId':group['imageId']},'comment':'k6 fixture'}})['createTrip']
                group['tripIds'].append(trip['id'])
        else:
            u.update({key:group[key] for key in ['partyId','inviteCode','ownerToken','regionCode','imageId','tripIds']})
            gql(u['token'],'mutation($c:String!){joinParty(inviteCode:$c){id}}',{'c':u['inviteCode']})
            for trip in u['tripIds']:
                gql(u['token'],'mutation($x:RecordTripInput!){recordTrip(input:$x){id}}',{'x':{'tripId':trip,'keyword':'PHOTO','image':{'imageId':u['imageId']},'comment':'k6 fixture'}})
        save(path,result)
        if (i+1)%10==0: print('prepared_users='+str(i+1),flush=True)
    print('fixture_manifest='+str(path),flush=True)

def cleanup(path):
    data=json.loads(path.read_text())
    if data.get('baseUrl')!=BASE: raise RuntimeError('Not a development fixture manifest')
    errors=0
    for u in reversed(data['users']):
        if u.get('deleted'):continue
        try:
            gql(u['token'],'mutation {withdraw}')
            u['deleted']=True;save(path,data)
        except Exception as error:
            errors+=1;print('cleanup_failed='+type(error).__name__,flush=True)
    if errors:raise RuntimeError('Some fixture accounts remain; rerun cleanup before tokens expire')
    print('fixture_users_deleted='+str(len(data['users'])),flush=True)

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('action',choices=['prepare','cleanup']);p.add_argument('--file',type=Path,required=True);p.add_argument('--users',type=int,default=100);p.add_argument('--trips',type=int,default=5);a=p.parse_args()
    if a.action=='prepare':prepare(a.file,a.users,a.trips)
    else:cleanup(a.file)
