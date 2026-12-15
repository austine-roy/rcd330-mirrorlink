#!/usr/bin/env python3
from pathlib import Path
import os
import subprocess

root = Path(__file__).resolve().parents[1]
java = Path(os.environ["JAVA_HOME"]) if os.environ.get("JAVA_HOME") else Path(subprocess.check_output(["/usr/libexec/java_home"], text=True).strip())
out = root / "build/tests"
out.mkdir(parents=True, exist_ok=True)
src = root / "app/src/main/java/dev/mirrorlink/lab"
subprocess.run([str(java / "bin/javac"), "--release", "8", "-d", str(out), str(src / "AndroidAutoEntry.java"), str(src / "MapsNavigation.java"), str(src / "SessionLimits.java"), str(src / "EventSubscriptions.java"), str(src / "LabIcon.java"), str(src / "HomeAppList.java"), str(src / "ProfileAppList.java"), str(src / "UnqualifiedAppList.java"), str(src / "ReferenceAppList.java"), str(src / "S6AudioHomeList.java"), str(src / "IdleRtpServer.java"), str(src / "PlaybackPcm.java"), str(src / "TouchMapping.java"), str(src / "ReferenceMirrorLinkWire.java"), str(src / "LabStatusScreen.java"), str(src / "DummyAppList.java"), str(src / "CarNetworkPolicy.java"), str(src / "ArmRequestPolicy.java"), str(src / "Protocol.java"), str(src / "DiscoveryServer.java"), str(src / "PhoneFrames.java"), str(src / "TestScreenServer.java"), str(root / "tests/TestScreenTest.java"), str(root / "tests/ProtocolTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.ProtocolTest"], check=True)

subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.TestScreenTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-d", str(out), str(root / "tools/TransportDiagnostics.java"), str(root / "tests/TransportDiagnosticsTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "TransportDiagnosticsTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/DummyCertificateTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.DummyCertificateTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/LifecycleTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.LifecycleTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/EventingTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.EventingTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/HomeEntryTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.HomeEntryTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/LegacyReferenceTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.LegacyReferenceTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/LegacyUnsignedTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.LegacyUnsignedTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/LegacyVersionTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.LegacyVersionTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/ProfileListingTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.ProfileListingTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/ProfileAudioDefaultsTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.ProfileAudioDefaultsTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/SoapHeadersTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.SoapHeadersTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/UnqualifiedListingTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.UnqualifiedListingTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/ReferenceServerTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.ReferenceServerTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/CertifiedListTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.CertifiedListTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/S6AudioHomeTest.java"), str(root / "tests/IdleRtpTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.S6AudioHomeTest"], check=True)

subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.IdleRtpTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/ShortDisplayTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.ShortDisplayTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/PhoneFramesTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.PhoneFramesTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/RfbIdleTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.RfbIdleTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/OptionalBridgesTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.OptionalBridgesTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/SessionLimitsTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.SessionLimitsTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/MapsContextTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.MapsContextTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/HeadunitLauncherTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.HeadunitLauncherTest"], check=True)

subprocess.run([str(java / "bin/javac"), "--release", "8", "-cp", str(out), "-d", str(out), str(root / "tests/LgBridgeTest.java")], check=True)
subprocess.run([str(java / "bin/java"), "-cp", str(out), "dev.mirrorlink.lab.LgBridgeTest"], check=True)
