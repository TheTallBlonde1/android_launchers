# Shrink, optimise and rename: dropping unused AndroidX code and shortening every name keeps the APK small and the code
# quick to load. Crash traces are readable again with build/outputs/mapping/release/mapping.txt (R8 writes it).
# Nothing here is looked up by name at run time except what the manifest and layouts name (R8 keeps those itself) and
# the framework's own HdmiDeviceInfo methods (HdmiStatus), which are not ours to rename.
-allowaccessmodification
-repackageclasses ''
-optimizationpasses 5
