pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/")
        }
        maven {
            url = uri("https://hd-l.github.io/KuiklyUISqlite")
        }
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/")
        }
        maven {
            url = uri("https://hd-l.github.io/KuiklyUISqlite")
        }
        maven {
            url = uri("https://raw.githubusercontent.com/AriaLEntropy/KuiklyGuide/gh-pages")
        }
    }
}

rootProject.name = "KuikAgentBus"
include(":core:platform")
include(":core:log")
include(":core:data")
include(":androidApp")
include(":shared")
