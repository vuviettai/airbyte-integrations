import requests,sys
for u in sys.argv[1:]:
  try:
    r=requests.get(u,timeout=20); print("OK ",u,r.status_code)
  except Exception as e: print("ERR",u,str(e)[-120:])
