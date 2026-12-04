# NeuroAura (Fabric 1.21.4, Yarn mappings)

Build: `./gradlew build` (Windows: `gradlew.bat build`), needs JDK 21. Jar: `build/libs/neuroaura-1.0.0.jar`.
Keys: `]` aura on/off, `[` learning on/off, Right Shift opens the settings screen (aura, learning, reach, FOV, min hits). Settings: `config/kitkatvisuals/neuroaura.properties`. Model file: `config/kitkatvisuals/neuroaura.model`.
Aura starts after 200 recorded hits. Thresholds are constants at the top of NeuroAura.java.
To use inside an existing mod instead: copy src/main/java/com/kitkatvisuals/neuroaura and call NeuroAura.init() from your ClientModInitializer.
