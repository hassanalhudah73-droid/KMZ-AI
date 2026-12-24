import unittest
from server import create_app
class ApiTest(unittest.TestCase):
    def setUp(self):
        self.token="x"*32
        self.client=create_app(self.token).test_client()
        self.headers={"Authorization":"Bearer "+self.token}
    def test_authentication(self):
        self.assertEqual(self.client.get("/v1/health").status_code,401)
        self.assertEqual(self.client.get("/v1/health",headers=self.headers).json["language"],"ha")
    def test_rights_and_type(self):
        self.assertEqual(self.client.post("/v1/jobs",headers=self.headers,data=b"bad",content_type="video/mp4").status_code,400)
        headers={**self.headers,"X-KMZ-Rights":"confirmed"}
        self.assertEqual(self.client.post("/v1/jobs",headers=headers,data=b"bad",content_type="text/plain").status_code,415)
    def test_missing_job(self):
        self.assertEqual(self.client.get("/v1/jobs/missing",headers=self.headers).status_code,404)
if __name__=="__main__":
    unittest.main()
