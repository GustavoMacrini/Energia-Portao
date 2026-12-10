plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}

// Compila fora do OneDrive: a sincronizacao trava arquivos durante a compilacao.
System.getenv("LOCALAPPDATA")?.let { base ->
    allprojects { layout.buildDirectory.set(file("$base/KateluoControl-build/${project.name}")) }
}
