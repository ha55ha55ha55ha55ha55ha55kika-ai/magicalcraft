# NeuroAura (Fabric 1.21.4, Yarn mappings)

Build: `./gradlew build` (Windows: `gradlew.bat build`), needs JDK 21. Jar: `build/libs/neuroaura-1.0.0.jar`.

Profiles: Right Shift opens the screen. Type a name and press Create (or click the Profile button to switch to an existing one). Each profile is a file in `config/kitkatvisuals/neuroaura-profiles/<name>.model`.
Recording: `[` or the Recording button starts and stops recording hits into the selected profile; stopping saves it. The aura is not recorded while it is on.
Aura: `]` or the Aura button. It needs a selected profile with at least 1 recorded hit; more hits give a closer imitation.
Settings: `config/kitkatvisuals/neuroaura.properties` (selected profile is stored there too). An old `neuroaura.model` is copied in as the profile `default` the first time the profiles folder is created.
To use inside an existing mod instead: copy src/main/java/com/kitkatvisuals/neuroaura and call NeuroAura.init() from your ClientModInitializer.
