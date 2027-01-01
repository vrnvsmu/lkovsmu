# JSON records used by Gson, account persistence and planner storage.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class ru.vrngmu.lko.data.model.** { *; }
-keepclassmembers class ru.vrngmu.lko.** { <fields>; }
-keep,allowoptimization class ru.vrngmu.lko.** extends androidx.work.ListenableWorker { *; }
