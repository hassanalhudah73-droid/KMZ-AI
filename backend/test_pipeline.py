"""Test timing and muxing with synthetic silent fixtures; no AI models downloaded."""
import tempfile
import unittest
import wave
from pathlib import Path
from pipeline import dub, ff, probe, RATE, UserError

class FixtureModels:
    def transcribe(self, path):
        return [(0.25,1.25,"test")]
    def translate(self, text):
        return "gwaji"
    def speak(self, text, destination):
        # Silence is a test fixture, never a substitute for a real model result.
        with wave.open(str(destination),"wb") as f:
            f.setnchannels(1); f.setsampwidth(2); f.setframerate(RATE)
            f.writeframes(bytes(RATE*4))

class PipelineTest(unittest.TestCase):
    def test_end_to_end_mux(self):
        with tempfile.TemporaryDirectory() as temp:
            folder=Path(temp)
            source=folder/"source.mp4"
            ff("-f","lavfi","-i","color=c=black:s=320x240:r=24","-f","lavfi","-i","anullsrc=r=16000:cl=mono","-t","2","-c:v","libx264","-c:a","aac",source)
            stages=[]
            out=dub(source,folder,FixtureModels(),lambda s,p:stages.append(s))
            self.assertTrue(out.is_file())
            self.assertAlmostEqual(probe(out),2,delta=.2)
            self.assertIn("combining",stages)
            with wave.open(str(folder/"dubbed.wav"),"rb") as f:
                self.assertEqual(f.getnframes(),2*RATE)
    def test_no_speech(self):
        with tempfile.TemporaryDirectory() as temp:
            folder=Path(temp)
            source=folder/"source.mp4"
            ff("-f","lavfi","-i","color=c=black:s=320x240:r=24","-f","lavfi","-i","anullsrc=r=16000:cl=mono","-t","1","-c:v","libx264","-c:a","aac",source)
            m=FixtureModels()
            m.transcribe=lambda _: []
            with self.assertRaises(UserError):
                dub(source,folder,m,lambda *_: None)
if __name__=="__main__":
    unittest.main()
