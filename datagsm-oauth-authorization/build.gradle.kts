dependencies {
    "implementation"(dependency.Dependencies.SPRING_MAIL)
    "implementation"(dependency.Dependencies.SPRING_OAUTH2_CLIENT)
    "implementation"(dependency.Dependencies.SPRING_SECURITY_WEBAUTHN)

    "implementation"(dependency.Dependencies.JJWT)
    "runtimeOnly"(dependency.Dependencies.JJWT_IMPL)
    "runtimeOnly"(dependency.Dependencies.JJWT_JACKSON)
}
