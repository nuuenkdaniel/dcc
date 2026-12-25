import tempfile
from pathlib import Path
from unittest import TestCase
from unittest.mock import patch
from uuid import uuid4
import mail_connector
import microsoft_mail as work

class WorkMailTests(TestCase):
    def setUp(self):
        directory=Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(work,'DIRECTORY',directory))
        self.enterContext(patch.object(work,'STATE',directory/'work.json'))
        self.client=self.enterContext(patch('imaplib.IMAP4_SSL')).return_value
        self.client.select.return_value=('OK',[])
        self.client.response.return_value=('UIDVALIDITY',[b'42'])
        self.app=self.enterContext(patch('msal.PublicClientApplication')).return_value
        self.app.initiate_device_flow.return_value={'user_code':'fake','message':'Synthetic login'}
        self.setup={'tenant':str(uuid4()),'client':str(uuid4()),'address':'user@example.invalid'}
        self.claims={'tid':self.setup['tenant'],'preferred_username':'USER@example.invalid'}
        self.app.acquire_token_by_device_flow.return_value={'access_token':'test','id_token_claims':self.claims}

    def test_activate_and_refresh(self):
        self.assertFalse(work.active())
        _,validity,address=work.connect_work(self.setup)
        self.assertTrue(validity.isdecimal())
        self.assertNotEqual(validity,'42')
        self.assertEqual(work.STATE.stat().st_mode & 0o777,0o600)
        self.client.select.assert_called_once_with('INBOX',readonly=True)
        method,callback=self.client.authenticate.call_args.args
        self.assertEqual(method,'XOAUTH2')
        self.assertEqual(callback(b''),b'user=user@example.invalid\x01auth=Bearer test\x01\x01')
        self.app.get_accounts.return_value=[{'username':address}]
        self.app.acquire_token_silent.return_value={'access_token':'refreshed'}
        self.assertEqual(mail_connector.connect('work')[1],validity)
        self.app.initiate_device_flow.assert_called_once()
        with self.assertRaises(ValueError):
            mail_connector.dispatch({'mode':'mail-html','account':'work','uid':'1','validity':'42'})
        self.client.uid.assert_not_called()

    def test_wrong_account_or_tenant(self):
        for key in self.claims:
            with patch.dict(self.claims,{key:'other'}),self.assertRaises(ValueError):
                work.connect_work(self.setup)
        self.client.authenticate.assert_not_called()
        self.assertFalse(work.active())

    def test_no_switch_on_denied_inbox(self):
        self.client.select.return_value=('NO',[])
        with self.assertRaises(ValueError):
            work.connect_work(self.setup)
        self.assertFalse(work.active())
        self.client.shutdown.assert_called_once()

    def test_no_fallback_on_expired_grant(self):
        work.connect_work(self.setup)
        self.app.get_accounts.return_value=[{'username':self.setup['address']}]
        self.app.acquire_token_silent.return_value=None
        with self.assertRaises(ValueError):
            mail_connector.connect('work')
        self.client.login.assert_not_called()
