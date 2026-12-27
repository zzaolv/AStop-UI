# App 自身的混淆规则；core-sdk 的规则由其 consumer-rules.pro 自动带入。

# 探针运行在 system_server，libxposed API 由 LSPosed 在运行期提供（core-sdk 里是 compileOnly），R8 看不到这些类：
# - 不对缺失的 libxposed API 报错；
# - 探针实现了 libxposed 的接口与模块入口，R8 不知道这些方法覆盖了库方法，可能改名或裁掉，框架运行期按接口调用就找不到，
#   所以整体保留探针的类名与成员。
-dontwarn io.github.libxposed.api.**
-keep class com.zeaolv.astop.probe.** { *; }
-keep class * extends io.github.libxposed.api.XposedModule {
    public <init>();
    public void on*(...);
    public boolean onHotReloading(...);
}
-keep class * implements io.github.libxposed.api.XposedInterface$Hooker {
    public java.lang.Object intercept(io.github.libxposed.api.XposedInterface$Chain);
}
