"""DCC Work mailbox. Only the interactive setup command can change the selected mailbox."""
import argparse
import fcntl
import hashlib
import imaplib
import json
import os
from pathlib import Path
import ssl
import tempfile
import uuid

DIRECTORY=Path.home()/'.config/dcc-mail'
STATE=DIRECTORY/'work.json'
SCOPES=['https://outlook.office.com/IMAP.AccessAsUser.All']

def active():
    # An unreadable configuration must not silently switch to the old Gmail account.
    try:
        STATE.lstat()
        return True
    except FileNotFoundError:
        return False

def _save(state):
    with tempfile.NamedTemporaryFile(mode='w',dir=DIRECTORY,delete=False) as file:
        try:
            json.dump(state,file)
            file.flush()
            os.fsync(file.fileno())
            os.replace(file.name,STATE)
        finally:
            Path(file.name).unlink(missing_ok=True)

def _open(address,token):
    client=imaplib.IMAP4_SSL('outlook.office365.com',993,ssl_context=ssl.create_default_context(),timeout=40)
    try:
        auth=f'user={address}\x01auth=Bearer {token}\x01\x01'.encode()
        client.authenticate('XOAUTH2',lambda challenge: b'' if challenge else auth)
        if client.select('INBOX',readonly=True)[0]!='OK':
            raise ValueError('Inbox unavailable')
        validity=client.response('UIDVALIDITY')[1][0].decode()
        if not validity.isdecimal():
            raise ValueError('Missing mailbox identity')
        # DCC keys by account slot + numeric validity + UID. Keep the existing
        # Gmail cache distinct even if both servers report the same UIDVALIDITY.
        namespace=int.from_bytes(hashlib.sha256(address.casefold().encode()).digest()[:16],'big')
        return client,f'9{namespace:039d}{validity}',address
    except Exception:
        client.shutdown()
        raise

def connect_work(setup=None):
    import msal
    DIRECTORY.mkdir(mode=0o700,parents=True,exist_ok=True)
    with (DIRECTORY/'work.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX)
        state=setup if setup is not None else json.loads(STATE.read_text())
        address=state['address']
        if not address.isascii() or not address.isprintable() or address.count('@')!=1:
            raise ValueError('Invalid work address')
        tenant=str(uuid.UUID(state['tenant']))
        cache=msal.SerializableTokenCache()
        if setup is None:
            cache.deserialize(state['cache'])
        app=msal.PublicClientApplication(str(uuid.UUID(state['client'])),
            authority='https://login.microsoftonline.com/'+tenant,token_cache=cache,timeout=20)
        if setup is not None:
            flow=app.initiate_device_flow(scopes=SCOPES)
            if 'user_code' not in flow:
                raise ValueError('Microsoft sign-in unavailable')
            print(flow['message'],flush=True)
            result=app.acquire_token_by_device_flow(flow)
            claims=result.get('id_token_claims',{})
            if claims.get('tid')!=tenant or claims.get('preferred_username','').casefold()!=address.casefold():
                raise ValueError('Microsoft did not verify the requested work identity')
        else:
            accounts=app.get_accounts(username=address)
            if len(accounts)!=1:
                raise ValueError('Reconnect work email')
            result=app.acquire_token_silent(SCOPES,account=accounts[0])
        if not result or not result.get('access_token'):
            raise ValueError('Reconnect work email')
        connection=_open(address,result['access_token'])
        try:
            if setup is not None or cache.has_state_changed:
                _save({**state,'cache':cache.serialize()})
        except Exception:
            connection[0].logout()
            raise
        return connection

if __name__=='__main__':
    import mail_connector  # load the bridge's mail virtual environment
    parser=argparse.ArgumentParser()
    for name in ('tenant','client','address'):
        parser.add_argument('--'+name,required=True)
    config=vars(parser.parse_args())
    try:
        inbox,_,_=connect_work(config)
    except Exception:
        raise SystemExit('Work mailbox unchanged. Check Microsoft consent, account, and IMAP access.')
    inbox.logout()
    print('Work inbox verified and connected read-only.')
