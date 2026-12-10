rootProject.name = "TerraBlock"

include(":core", ":client", ":server", ":web")

// Example core mod; `./gradlew :example-amber:jar` writes examples/mods/amber.jar
include(":example-amber")
project(":example-amber").projectDir = file("examples/mods/amber-core")
