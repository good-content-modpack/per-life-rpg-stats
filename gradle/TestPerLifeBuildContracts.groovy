// Standalone Groovy regression; parses class definitions, never evaluates Gradle script bodies.
import org.gradle.api.GradleException

def classes = new GroovyClassLoader(this.class.classLoader)
classes.parseClass(new File(args[0], 'artifact-contract.gradle'))
classes.parseClass(new File(args[0], 'native-gametest-fixture.gradle'))
def artifact = classes.loadClass('PerLifeArtifactContract')
def nativeLog = classes.loadClass('PerLifeNativeLog')

def refmap = new File(args[1]).getText('UTF-8')
artifact.verifyMappings(refmap)
for (invalid in ['{}', '{"mappings":{},"data":{"searge":{}}}', refmap.replace('m_5922_', 'm_1111_'),
                 refmap.replace('"searge"', '"notch"')]) {
    try { artifact.verifyMappings(invalid); throw new AssertionError((Object)'invalid refmap accepted') }
    catch (GradleException expected) { }
}
artifact.verifyHudProvider(new File(args[2]), '1.0.1')
try { artifact.verifyHudProvider(new File(args[2]), '1.0.0'); throw new AssertionError((Object)'wrong HUD version accepted') }
catch (GradleException expected) { }

def prefix = '[01Jan2026 00:00:00.000] [Server thread/INFO] [net.minecraft.gametest.framework.GameTestServer/]: '
def positive = prefix + '========= 8 GAME TESTS COMPLETE ======================\n' +
        prefix + 'All 8 required tests passed :)\n'
nativeLog.verify(positive + prefix + 'quoted [main/ERROR] is not a record severity\n', 8)
for (invalid in [positive.replace('GameTestServer/', 'FakeGameTestServer/'),
                 positive.readLines().collect { prefix + 'quoted replay: ' + it }.join('\n'),
                 positive + positive, positive + '[main/FATAL] client failed unexpectedly\n']) {
    try { nativeLog.verify(invalid, 8); throw new AssertionError((Object)'non-native completion accepted') }
    catch (GradleException expected) { }
}
println('validated the compiled production refmap, provider metadata and exact native log grammar')
