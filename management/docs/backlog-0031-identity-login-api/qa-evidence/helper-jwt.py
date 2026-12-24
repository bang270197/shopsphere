import sys,json,base64,hmac,hashlib
t=sys.stdin.read().strip(); secret=sys.argv[1].encode() if len(sys.argv)>1 else None
h,p,s=t.split('.')
d=lambda x: json.loads(base64.urlsafe_b64decode(x+'='*(-len(x)%4)))
print('header',json.dumps(d(h))); c=d(p); print('claims',json.dumps(c))
print('exp-iat',c['exp']-c['iat'])
if secret:
    sig=base64.urlsafe_b64encode(hmac.new(secret,(h+'.'+p).encode(),hashlib.sha256).digest()).rstrip(b'=').decode()
    print('signature_valid',sig==s)
