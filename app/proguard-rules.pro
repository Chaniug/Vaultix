# Vaultix ProGuard 规则
# 参考文档：Docs/11-工程规范与构建体系.md（注意保留序列化模型与 JNI 符号）

# 保留注解与泛型签名（Room / 序列化数据类依赖）
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses
-dontwarn org.jetbrains.annotations.**
-dontwarn kotlinx.serialization.**

# Hilt / KSP 生成代码
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper

# 后续 KDBX / Bitwarden 数据模型将在此追加 -keep 规则，避免混淆破坏序列化

# ── ITGSA SharedView Kit 1.0.0.5（与 AAR 内嵌 proguard.txt 保持一致）──
# 本地 files() 依赖不会被 AGP 自动合入内嵌 proguard.txt，必须显式保留 ROM 反射桥契约。
-keeppackagenames com.itgsa.animation.sharedview.**

-keep public class com.itgsa.animation.sharedview.ViewAnimationManager { public *; }
-keep public class com.itgsa.animation.sharedview.ViewAnimationConfig { public *; }
-keep public class com.itgsa.animation.sharedview.ViewAnimationExtras { public *; }
-keep public class com.itgsa.animation.sharedview.ViewAnimationType { public *; }
-keep public interface com.itgsa.animation.sharedview.ViewAnimationListener { *; }

-keep class com.itgsa.animation.sharedview.internal.stub.CommonStubProtocolDelegate {
    public <init>();
}

-keep class com.itgsa.animation.sharedview.internal.stub.CommonStubProtocolDelegate$CommonListenerAdapter {
    public void onAnimationStart(int);
    public void onAnimationCancel(int);
    public void onAnimationEnd(int);
}
-dontwarn com.androidex.animation.sharedview.**

# ROM supplies the runtime implementation. Do not optimize calls using the
# placeholder method bodies, or rename the ROM contract in the host application.
-keep class com.androidex.animation.sharedview.** { *; }

# ---- 荣耀通透控件 Kit 官方 AAR 内置混淆规则（原样合并，保证 Release 反射不丢类） ----
# 保留对外公开 API
-keep class com.hihonor.uikit.transparency.api.HnVisualEffectLayout {
    public *;
}

-keep class com.hihonor.uikit.transparency.api.HnVisualEffect {
    public *;
}

-keep class com.hihonor.uikit.transparency.api.HnGlassEffect {
    public *;
}

-keep class com.hihonor.uikit.transparency.api.HnGradientBlurEffect {
    public *;
}

-keep interface com.hihonor.uikit.transparency.api.IColorChangedReceiver {
    *;
}

-keep enum com.hihonor.uikit.transparency.api.HnMaterialType {
    *;
}

-keep enum com.hihonor.uikit.transparency.api.HnSceneType {
    *;
}

-keep enum com.hihonor.uikit.transparency.api.HnBlurGradientBlurDirection {
    *;
}

-keep class com.hihonor.uikit.transparency.effect.drawable.ShapeFillDrawable {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.effect.drawable.ShapeShadowDrawable {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.effect.drawable.ShapeStrokeDrawable {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.effect.drawable.GradientBackgroundDrawable {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.view.IStylable {
    *;
}

-keep class com.hihonor.uikit.transparency.view.IStylableBase {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.listener.IColorChangedReceiver {
    *;
}


-keep class com.hihonor.android.vieweffect.effects.api.HnNoiseLightEffect {
    *;
}

-keep class com.hihonor.uikit.transparency.strategy.material.DefaultStrategy$ColorStyleDrawable {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.data.repo.highgrade.** {
    <init>(...);
}
-keep class com.hihonor.uikit.transparency.data.repo.midgrade.** {
    <init>(...);
}
-keep class com.hihonor.uikit.transparency.data.repo.lowgrade.** {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.annotation.** {*;}

-keep class com.hihonor.uikit.transparency.data.repo.compat.** {
    <init>(...);
}

-keep class com.hihonor.uikit.transparency.adapters.** {
    *;
}

-keep class com.hihonor.uikit.transparency.style.IHnMaterialProvider {
    *;
}
-keep class com.hihonor.uikit.transparency.style.AbsViewStyle {
    *;
}

-keep class * extends com.hihonor.uikit.transparency.style.AbsViewStyle {
    *;
}

-keep class com.hihonor.uikit.transparency.effect.material.strategy.AbsStrategy {
    *;
}

-keep class * extends com.hihonor.uikit.transparency.effect.material.strategy.AbsStrategy {
    *;
}

-keep class com.hihonor.uikit.transparency.style.StyleConfig {
    *;
}

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keep class com.hihonor.uikit.transparency.widget.HnTransFrameLayout {
    public <init>(android.content.Context, android.util.AttributeSet);
}

-keep class com.hihonor.uikit.transparency.widget.HnTransLinearLayout {
    public <init>(android.content.Context, android.util.AttributeSet);
}

-keep class com.hihonor.uikit.transparency.widget.HnTransRelativeLayout {
    public <init>(android.content.Context, android.util.AttributeSet);
}

-keep class com.hihonor.uikit.transparency.widget.HnTransViewGroup {
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keep class com.hihonor.android.os.SystemPropertiesEx {
    void set*(***);
    *** get*();
}

-keep class com.hihonor.android.app.ActivityManagerEx {
    getActivityWindowMode(...);
}

-keep class com.hihonor.android.app.UiModeManagerEx {
    *;
}

-keep class com.hihonor.android.graphics.material.HnMaterialManager {
    *;
}

-keep class com.hihonor.android.graphics.material.HnMaterialManager$IColorPickListenerEx {*;}

-keep class com.hihonor.android.content.res.ResourcesEx {
    isPackageInThemes(...);
    isColorInThemes(...);
}

-keep class com.hihonor.android.cust.HwCfgFilePolicy {
    getCloudCfgBoolValue(...);
}

-keep class com.hihonor.android.vieweffect.effects.api.HnLocalLightEffect {
    applyVisualEffect(...);
    unApply(...);
    setShapeProvider(...);
}

-keep class com.hihonor.android.vieweffect.effects.api.HnVisualEffectFactory {
    createLocalLightEffect(...);
}

-keep class com.hihonor.android.vieweffect.effects.api.HnShapeOutline {*;}

-keep class com.hihonor.android.view.HnBlurParametersEx {*;}

# 保留反射使用的代理类和接口
-keep class com.hihonor.android.vieweffect.effects.api.HnShapeOutlineProvider {*;}

-keep class com.hihonor.uikit.hnmagicsystem.dynamicproxy.HnShapeOutlineProviderProxy {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.dynamicproxy.ColorPickListenerExProxy {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.dynamicproxy.ColorChangedReceiverProxy {
    *;
}

# 保留反射使用的兼容性类
-keep class com.hihonor.uikit.hnmagicsystem.compatibility.FwkCompat {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.compatibility.ResLoaderCompat {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.compatibility.TransparencyCompat {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.app.ActivityManagerEx {
    *;
}

# 保留反射工具类
-keep class com.hihonor.uikit.hnmagicsystem.utils.HwReflectUtil {
    public *;
}

-keep class com.hihonor.uikit.hnmagicsystem.utils.ClassChecker {
    *;
}

# 保留反射使用的图形效果类
-keep class com.hihonor.uikit.hnmagicsystem.vieweffect.effects.api.HnShapeOutline {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.vieweffect.effects.api.HnShapeOutlineProvider {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.graphics.material.HnMaterialManager {
    *;
}

-keep class com.hihonor.uikit.hnmagicsystem.graphics.material.atomiceffect.ShapeParamEx {
    *;
}

-keep,allowshrinking class com.hihonor.uikit.hnmagicsystem.compatibility.TransparencyPlatform {
    *;
}

-keep, allowshrinking class com.hihonor.uikit.hncurvatureround.widget.HnSimpleCurvatureRoundDrawable {
    <init>(...);
}
#

# Add library specific ProGuard rules here.

# 保留反射相关的类和成员
-keep class com.hihonor.uikit.hwcommon.utils.HwReflectUtil {
    public *;
}

# 保留所有可能通过反射调用的方法
-keepclassmembers class com.hihonor.hwcommon.** {
    @android.support.annotation.Keep *;
    @androidx.annotation.Keep *;
}

-keepattributes *Annotation*

-keepclassmembernames class com.hihonor.uikit.hwcommon.utils.HnHieventUtil {
    private static void init();
    public static void reportHievent(...);
    public static void reportWindowTypeWidgets(...);
}

-keepclassmembernames class com.hihonor.uikit.hwcommon.utils.HwVibrateUtil {
    private static java.lang.reflect.Method sIsSupportHwVibrator;
    private static java.lang.reflect.Method sSetHwVibrator;
    private static java.lang.reflect.Method sStopHwVibrator;
    private static java.lang.reflect.Method sPerformHwHapticFeedback;
    public static java.lang.String getVibratorNum();
    public static boolean vibrator(...);
    public static boolean stopVibrator(...);
    public static boolean isSupportHwVibrator(...);
    private static boolean hapticFeedback(...);
}

-keepclassmembernames class com.hihonor.uikit.hwcommon.widget.HnPickerDialogLayout {
    private static java.lang.reflect.Method sGetActivityThread;
    private static java.lang.reflect.Method sGetDecoSafeRectMethod;
    private static java.lang.reflect.Method sGetDisplayDecoMode;
    private boolean isWidthShort();
}

# 保留HnPickerDialogLayout中反射使用的类名常量
-keep class com.hihonor.uikit.hwcommon.widget.HnPickerDialogLayout {
    private static final java.lang.String HW_FRAMEWORK_FACTORY_NAME;
    private static final java.lang.String HW_ACTIVITY_THREAD_NAME;
}

-keep class com.hihonor.uikit.hncompatibletools.utils.NameConstants {
    private static final java.lang.String CLASS_NAME_VIBRATOREX;
    private static final java.lang.String CLASS_NAME_VIEWEX;
    private static final java.lang.String CLASS_NAME_FEEDBACKCONSTANTSEX;
    private static final java.lang.String CLASS_NAME_HIEVENT;
    private static final java.lang.String CLASS_NAME_HIVIEW;
    private static final java.lang.String CLASS_NAME_ACTIVITYMANAGEREX;
}

# 保留HnHoverUtil中反射使用的PointerIcon字段
-keepclassmembers class android.view.PointerIcon {
    public static <fields>;
}

# 保留反射工具类
-keep class com.hihonor.uikit.hwresources.utils.HwWidgetInstantiator {
    public *;
}

-keep class com.hihonor.uikit.hwresources.utils.HwWidgetCompat {
    public *;
}

# 保留通过反射实例化的Widget类
-keep class com.hihonor.uikit.hwresources.widget.** {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# 保留反射调用的方法
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
    @androidx.annotation.Keep <fields>;
}


# Translucent Kit 设备档位/材质检测类（直接调用，保持公开签名）
-keep class com.hihonor.uikit.transparency.configuration.TransparencyFeatureConfig { *; }

# Risk Detect Kit（magic-android jar）：内部经系统服务/反射通信，保持类与方法名
-keep class com.hihonor.android.security.riskdetect.** { *; }

# Translucent Kit 裸 AAR 不含拆分模块 R 类（hncurvatureround.R$integer / hnfeattransparency.R$styleable），
# 库内分支引用在 ROM 完整组件下解析；按 R8 missing_rules.txt 官方建议显式声明避免 release 构建误报中断。
-dontwarn com.hihonor.uikit.hncurvatureround.R$integer
-dontwarn com.hihonor.uikit.hnfeattransparency.R$styleable
