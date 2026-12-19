package com.starcabin.spatial.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ParticleComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.particle.ParticleBlendingMode
import com.pico.spatial.core.ecs.particle.ParticleColorGradient
import com.pico.spatial.core.ecs.particle.ParticleColorGradientMode
import com.pico.spatial.core.ecs.particle.ParticleColorMode
import com.pico.spatial.core.ecs.particle.ParticleColorType
import com.pico.spatial.core.ecs.particle.ParticleColorVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleEmissionLocation
import com.pico.spatial.core.ecs.particle.ParticleEmitterShape
import com.pico.spatial.core.ecs.particle.ParticleEmitterShapeType
import com.pico.spatial.core.ecs.particle.ParticleFloatVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleMaterialType
import com.pico.spatial.core.ecs.particle.ParticleSpace
import com.pico.spatial.core.ecs.particle.ParticleVaryingPropertyType
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3

private const val VFX_TAG = "StarCabinVfxKit"

/**
 * V7 AAA Native PICO OS 6 C++ GPU Particle & Cinema Spotlight Engine:
 * Replaces flat 2D billboard quad stickers with genuine hardware-simulated GPU particles:
 * 1) Interstellar Gargantua Black Hole Swirling Accretion Vortex (`isVortexEnabled + vortexInflow`)
 * 2) Europa-IX Magnetic Gravity Extractor Stream (`isAttractorEnabled` pulling sparkling cryo-crystals straight into tool muzzle!)
 * 3) Europa-IX 3D Curl-Noise Polar Snow & Rising Geothermal Fissure Cryo-Vapor (`isNoiseEnabled`)
 * 4) Cozy Cabin Edison Sunbeam Dust Motes & Hangar Ambient Industrial Motes
 * 5) Real `SpotLightComponent` Gallery & Industrial Floodlights (NASA Voyager Floor Exhibit, Hangar Bay, Europa Drill Rig)
 */
class StarCabinVfxKit(
    private val stageRoot: Entity,
    private val spaceGroup: Entity,
    private val cockpitGroup: Entity,
    private val hangarEnvGroup: Entity,
    private val europaEnvGroup: Entity,
    private val homeMuseumRoot: Entity,
) {
    private var texSoftEmber: TextureResource? = null
    private var texIceCrystal: TextureResource? = null

    private var blackHoleVortexEntity: Entity? = null
    private var blackHoleVortexComp: ParticleComponent? = null

    private var extractorStreamEntity: Entity? = null
    private var extractorStreamComp: ParticleComponent? = null

    private var europaSnowEntity: Entity? = null
    private var europaSnowComp: ParticleComponent? = null

    private var europaMistEntity: Entity? = null
    private var europaMistComp: ParticleComponent? = null

    private var cockpitMotesEntity: Entity? = null
    private var cockpitMotesComp: ParticleComponent? = null

    private var hangarMotesEntity: Entity? = null
    private var hangarMotesComp: ParticleComponent? = null

    // Real PICO Filament SpotLights for cinema key pools!
    private var voyagerSpotLight: SpotLightComponent? = null
    private var voyagerSpotEntity: Entity? = null
    private var europaDrillSpot: SpotLightComponent? = null
    private var hangarDeckSpot: SpotLightComponent? = null

    fun init() {
        texSoftEmber = runCatching { TextureResource.load("textures/ptx_soft_ember.png", LoadType.FROM_ASSETS) }
            .onFailure { Log.w(VFX_TAG, "Soft ember sprite skip: ${it.message}") }.getOrNull()
        texIceCrystal = runCatching { TextureResource.load("textures/ptx_ice_crystal.png", LoadType.FROM_ASSETS) }
            .onFailure { Log.w(VFX_TAG, "Ice crystal sprite skip: ${it.message}") }.getOrNull()

        buildPhaseSparks()
        buildBlackHoleAccretionVortex()
        buildExtractorMagneticStream()
        buildEuropaPolarSnowAndFissureMist()
        buildCabinAndHangarAmbientMotes()
        buildCinemaSpotLights()
        Log.i(VFX_TAG, "Initialized V7 PICO Native GPU Particle & Cinema SpotLight Rig")
    }

    private fun buildBlackHoleAccretionVortex() {
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 4.0f
                birthRate = 110f
                lifetime = 5.5f
                startSize = 1.65f
                startSpeed = 4.2f
                emitSpreadingAngle = 12f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.TORUS,
                    Vector3(36f, 36f, 36f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    14f,
                )
                mainSimulation.apply {
                    maxParticleCount = 620
                    simulationSpace = ParticleSpace.LOCAL
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 1.45f, 0.85f)
                    startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 3.8f, 2.2f)
                    lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 5.2f, 2.0f)
                    startColor = ParticleColorVaryingProperty(
                        ParticleVaryingPropertyType.RANDOM,
                        Color4(1.0f, 0.90f, 0.62f, 0.90f),
                        Color4(0.10f, 0.25f, 0.30f, 0.15f),
                    )
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(
                        Color4(1.0f, 0.96f, 0.82f, 0.95f),
                        Color4(0.85f, 0.28f, 0.06f, 0.0f),
                        ParticleColorType.GRADIENT,
                        Color4(1.0f, 0.68f, 0.24f, 0.85f),
                        ParticleColorGradientMode.LINEAR,
                    )
                    isVortexEnabled = true
                    vortexStrength = 6.8f
                    vortexDirection = Vector3(0.18f, 1.0f, 0.12f)
                    vortexInflow = 2.4f
                    isNoiseEnabled = true
                    noiseStrength = 1.1f
                    noiseScale = 0.06f
                    noiseOctaves = 2
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(1.0f, 0.84f, 0.48f, 0.92f)
                        texSoftEmber?.let { baseColorMap = it }
                    }
                }
            }
            blackHoleVortexComp = pc
            blackHoleVortexEntity = Entity().apply {
                setName("GpuVfx_BlackHoleAccretionVortex")
                components.set(TransformComponent().apply {
                    setPosition(Vector3(0f, 4.2f, -104f))
                    setEulerAngles(EulerAngles(14f, 0f, -10f))
                })
                components.set(pc)
                enabled = false
            }.also { spaceGroup.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "BlackHole vortex particle init warning: ${it.message}") }
    }

    private val phaseSparks = mutableListOf<Pair<Entity, ParticleComponent>>()

    fun phase(active: Boolean, left: Vector3, right: Vector3, joining: Boolean) {
        phaseSparks.forEachIndexed { i, (node, fx) ->
            node.enabled = active
            fx.isEmitting = active
            if (active) {
                val p = if (i == 0) left else right
                node.components[TransformComponent::class.java]?.setPosition(p)
                fx.mainSimulation.attractorCenter = Vector3(p.x, p.y + if (joining) 0f else .4f, p.z)
            }
        }
    }

    private fun buildPhaseSparks() {
        repeat(2) { index ->
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                birthRate = 850f
                lifetime = .5f
                startSize = .007f
                startSpeed = .23f
                emitSpreadingAngle = 180f
                emitterShape = ParticleEmitterShape(ParticleEmitterShapeType.SPHERE,
                    Vector3(.083f,.11f,.08f),ParticleEmissionLocation.VOLUME,360f,.02f)
                mainSimulation.apply {
                    maxParticleCount = 600
                    simulationSpace = ParticleSpace.WORLD
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM,.009f,.003f)
                    isAttractorEnabled = true
                    attractorStrength = 2.8f
                    isNoiseEnabled = true
                    noiseStrength = .34f
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(Color4(1f,.67f,.24f,1f),
                        Color4(.14f,.52f,1f,0f),ParticleColorType.GRADIENT,
                        Color4(.38f,.85f,1f,.88f),ParticleColorGradientMode.LINEAR)
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        texSoftEmber?.let { baseColorMap = it }
                    }
                }
            }
            val e = Entity().apply {
                setName("PhaseSpark$index")
                components.set(TransformComponent())
                components.set(pc)
                enabled = false
            }
            stageRoot.addChild(e)
            phaseSparks.add(e to pc)
        }
    }

    private fun buildExtractorMagneticStream() {
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 0.35f
                birthRate = 220f
                lifetime = 0.95f
                startSize = 0.055f
                startSpeed = 1.2f
                emitSpreadingAngle = 65f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.SPHERE,
                    Vector3(0.55f, 0.55f, 0.55f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    0.1f,
                )
                mainSimulation.apply {
                    maxParticleCount = 320
                    simulationSpace = ParticleSpace.WORLD
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.052f, 0.028f)
                    startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 1.1f, 0.5f)
                    lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.88f, 0.25f)
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(
                        Color4(0.32f, 0.98f, 1.0f, 0.98f),
                        Color4(0.92f, 0.99f, 1.0f, 0.0f),
                        ParticleColorType.GRADIENT,
                        Color4(0.56f, 0.96f, 1.0f, 0.92f),
                        ParticleColorGradientMode.LINEAR,
                    )
                    isAttractorEnabled = true
                    attractorStrength = 18.5f
                    attractorCenter = Vector3(0.30f, 1.24f, -0.68f)
                    isNoiseEnabled = true
                    noiseStrength = 0.55f
                    noiseScale = 1.4f
                    noiseOctaves = 2
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(0.45f, 0.96f, 1.0f, 0.96f)
                        texIceCrystal?.let { baseColorMap = it }
                    }
                }
            }
            extractorStreamComp = pc
            extractorStreamEntity = Entity().apply {
                setName("GpuVfx_GravityExtractorStream")
                components.set(TransformComponent().apply { setPosition(Vector3(3.6f, 0.35f, -4.4f)) })
                components.set(pc)
                enabled = false
            }.also { stageRoot.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Extractor stream particle init warning: ${it.message}") }
    }

    private fun buildEuropaPolarSnowAndFissureMist() {
        // 1) 3D Curl-Noise Polar Blowing Ice Snowflakes
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 3.0f
                birthRate = 55f
                lifetime = 7.0f
                startSize = 0.032f
                startSpeed = 0.45f
                emitSpreadingAngle = 25f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.BOX,
                    Vector3(18f, 6.5f, 18f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    0.1f,
                )
                mainSimulation.apply {
                    maxParticleCount = 380
                    simulationSpace = ParticleSpace.LOCAL
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.028f, 0.016f)
                    lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 6.5f, 2.2f)
                    isMotionEnabled = true
                    acceleration = Vector3(0.32f, -0.35f, 0.14f)
                    isNoiseEnabled = true
                    noiseStrength = 0.65f
                    noiseScale = 0.45f
                    noiseAnimationSpeed = 0.4f
                    noiseOctaves = 2
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(
                        Color4(0.88f, 0.95f, 1.0f, 0.0f),
                        Color4(0.86f, 0.94f, 1.0f, 0.62f),
                        ParticleColorType.GRADIENT,
                        Color4(0.92f, 0.97f, 1.0f, 0.55f),
                        ParticleColorGradientMode.LINEAR,
                    )
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(0.90f, 0.96f, 1.0f, 0.68f)
                        texIceCrystal?.let { baseColorMap = it }
                    }
                }
            }
            europaSnowComp = pc
            europaSnowEntity = Entity().apply {
                setName("GpuVfx_EuropaPolarSnow")
                components.set(TransformComponent().apply { setPosition(Vector3(1.5f, 3.6f, -4.5f)) })
                components.set(pc)
                enabled = false
            }.also { europaEnvGroup.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Europa snow particle init warning: ${it.message}") }

        // 2) Rising Geothermal Cryo-Mist from the Drill Rig Ice Fissure
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 2.0f
                birthRate = 28f
                lifetime = 3.8f
                startSize = 0.52f
                startSpeed = 0.42f
                emitSpreadingAngle = 22f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.BOX,
                    Vector3(1.1f, 0.25f, 4.2f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    0.1f,
                )
                mainSimulation.apply {
                    maxParticleCount = 120
                    simulationSpace = ParticleSpace.LOCAL
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.58f, 0.28f)
                    lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 3.6f, 1.0f)
                    isMotionEnabled = true
                    acceleration = Vector3(0.08f, 0.24f, 0.04f)
                    isNoiseEnabled = true
                    noiseStrength = 0.35f
                    noiseScale = 0.65f
                    noiseOctaves = 2
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(
                        Color4(0.32f, 0.88f, 0.96f, 0.28f),
                        Color4(0.55f, 0.92f, 1.0f, 0.0f),
                        ParticleColorType.GRADIENT,
                        Color4(0.38f, 0.90f, 0.98f, 0.18f),
                        ParticleColorGradientMode.LINEAR,
                    )
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(0.38f, 0.90f, 0.98f, 0.30f)
                        texSoftEmber?.let { baseColorMap = it }
                    }
                }
            }
            europaMistComp = pc
            europaMistEntity = Entity().apply {
                setName("GpuVfx_EuropaFissureMist")
                components.set(TransformComponent().apply { setPosition(Vector3(3.6f, -0.35f, -4.6f)) })
                components.set(pc)
                enabled = false
            }.also { europaEnvGroup.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Europa mist particle init warning: ${it.message}") }
    }

    private fun buildCabinAndHangarAmbientMotes() {
        // Subtle warm floating dust motes inside the cozy cockpit cabin
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 2.0f
                birthRate = 9f
                lifetime = 6.5f
                startSize = 0.008f
                startSpeed = 0.025f
                emitSpreadingAngle = 180f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.BOX,
                    Vector3(1.5f, 0.9f, 1.4f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    0.1f,
                )
                mainSimulation.apply {
                    maxParticleCount = 55
                    simulationSpace = ParticleSpace.LOCAL
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.008f, 0.004f)
                    isNoiseEnabled = true
                    noiseStrength = 0.05f
                    noiseScale = 1.2f
                    isColorGradientEnabled = true
                    colorGradient = ParticleColorGradient(
                        Color4(1.0f, 0.84f, 0.56f, 0.36f),
                        Color4(1.0f, 0.82f, 0.52f, 0.0f),
                        ParticleColorType.GRADIENT,
                        Color4(1.0f, 0.84f, 0.54f, 0.28f),
                        ParticleColorGradientMode.LINEAR,
                    )
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(1.0f, 0.85f, 0.58f, 0.38f)
                        texSoftEmber?.let { baseColorMap = it }
                    }
                }
            }
            cockpitMotesComp = pc
            cockpitMotesEntity = Entity().apply {
                setName("GpuVfx_CockpitDustMotes")
                components.set(TransformComponent().apply { setPosition(Vector3(0f, 0.42f, -0.15f)) })
                components.set(pc)
                enabled = false
            }.also { cockpitGroup.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Cockpit motes particle init warning: ${it.message}") }

        // Subtle atmospheric industrial motes drifting through BAY-07 Hangar floodlights
        runCatching {
            val pc = ParticleComponent().apply {
                isLoop = true
                isEmitting = false
                warmupDuration = 2.0f
                birthRate = 24f
                lifetime = 7.0f
                startSize = 0.028f
                startSpeed = 0.08f
                emitSpreadingAngle = 180f
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.BOX,
                    Vector3(12f, 5.5f, 12f),
                    ParticleEmissionLocation.VOLUME,
                    360f,
                    0.1f,
                )
                mainSimulation.apply {
                    maxParticleCount = 140
                    simulationSpace = ParticleSpace.LOCAL
                    startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.025f, 0.012f)
                    isNoiseEnabled = true
                    noiseStrength = 0.12f
                    noiseScale = 0.5f
                    material.apply {
                        materialType = ParticleMaterialType.DEFAULT_UNLIT
                        blendingMode = ParticleBlendingMode.ADDITIVE
                        colorMode = ParticleColorMode.MULTIPLY
                        baseColor = Color4(0.95f, 0.92f, 0.84f, 0.30f)
                        texSoftEmber?.let { baseColorMap = it }
                    }
                }
            }
            hangarMotesComp = pc
            hangarMotesEntity = Entity().apply {
                setName("GpuVfx_HangarAtmosphereMotes")
                components.set(TransformComponent().apply { setPosition(Vector3(0f, 3.2f, -3.0f)) })
                components.set(pc)
                enabled = false
            }.also { hangarEnvGroup.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Hangar motes particle init warning: ${it.message}") }
    }

    private fun buildCinemaSpotLights() {
        // 1) Smithsonian Gallery Ceiling SpotLight illuminating the 1:4 Gold-Foil Voyager Probe in real living room!
        runCatching {
            val spot = SpotLightComponent(Color4(1.0f, 0.94f, 0.84f, 1f), 620f, 5.5f, 18f, 38f, false)
            voyagerSpotLight = spot
            voyagerSpotEntity = Entity().apply {
                setName("SpotLight_VoyagerGallery")
                components.set(TransformComponent().apply {
                    setPosition(Vector3(0.92f, 2.35f, -1.85f))
                    setEulerAngles(EulerAngles(-72f, 0f, 0f))
                })
                components.set(spot)
                enabled = false
            }.also { homeMuseumRoot.addChild(it) }
        }.onFailure { Log.w(VFX_TAG, "Voyager spotlight skip: ${it.message}") }

        // 2) Europa Halogen Floodlight Tower SpotLight hitting the ice-core drill pad & snow!
        runCatching {
            val spot = SpotLightComponent(Color4(1.0f, 0.84f, 0.58f, 1f), 2600f, 22f, 28f, 58f, false)
            europaDrillSpot = spot
            europaEnvGroup.addChild(Entity().apply {
                setName("SpotLight_EuropaFloodTower")
                components.set(TransformComponent().apply {
                    setPosition(Vector3(1.2f, 4.8f, -9.8f))
                    setEulerAngles(EulerAngles(-42f, -24f, 0f))
                })
                components.set(spot)
            })
        }.onFailure { Log.w(VFX_TAG, "Europa spotlight skip: ${it.message}") }

        // 3) Hangar BAY-07 Overhead Industrial Work SpotLight illuminating parked starship & counter!
        runCatching {
            val spot = SpotLightComponent(Color4(1.0f, 0.90f, 0.72f, 1f), 2400f, 22f, 32f, 62f, false)
            hangarDeckSpot = spot
            hangarEnvGroup.addChild(Entity().apply {
                setName("SpotLight_HangarWorkBay")
                components.set(TransformComponent().apply {
                    setPosition(Vector3(-0.5f, 7.6f, -1.2f))
                    setEulerAngles(EulerAngles(-62f, 18f, 0f))
                })
                components.set(spot)
            })
        }.onFailure { Log.w(VFX_TAG, "Hangar spotlight skip: ${it.message}") }
    }

    fun syncState(
        inSpace: Boolean,
        inBlackHole: Boolean,
        showHangarEnv: Boolean,
        showEuropaEnv: Boolean,
        inCockpit: Boolean,
        voyagerPos: Vector3?,
    ) {
        blackHoleVortexEntity?.enabled = inBlackHole
        blackHoleVortexComp?.isEmitting = inBlackHole

        europaSnowEntity?.enabled = showEuropaEnv
        europaSnowComp?.isEmitting = showEuropaEnv
        europaMistEntity?.enabled = showEuropaEnv
        europaMistComp?.isEmitting = showEuropaEnv

        hangarMotesEntity?.enabled = showHangarEnv
        hangarMotesComp?.isEmitting = showHangarEnv

        cockpitMotesEntity?.enabled = inSpace && inCockpit
        cockpitMotesComp?.isEmitting = inSpace && inCockpit

        val showVoyagerSpot = !inSpace && voyagerPos != null
        voyagerSpotEntity?.enabled = showVoyagerSpot
        if (voyagerPos != null) {
            voyagerSpotEntity?.components?.get(TransformComponent::class.java)
                ?.setPosition(Vector3(voyagerPos.x, voyagerPos.y + 2.25f, voyagerPos.z + 0.42f))
        }
        voyagerSpotLight?.intensity = if (showVoyagerSpot) 620f else 0f
        europaDrillSpot?.intensity = if (showEuropaEnv) 2600f else 0f
        hangarDeckSpot?.intensity = if (showHangarEnv) 2400f else 0f
    }

    fun updateBlackHoleCenter(pos: Vector3) {
        blackHoleVortexEntity?.components?.get(TransformComponent::class.java)?.setPosition(pos)
    }

    fun updateExtractorStream(active: Boolean, sourceStagePos: Vector3, muzzleStagePos: Vector3) {
        extractorStreamEntity?.enabled = active
        extractorStreamComp?.let { pc ->
            pc.isEmitting = active
            if (active) {
                extractorStreamEntity?.components?.get(TransformComponent::class.java)?.setPosition(sourceStagePos)
                pc.mainSimulation.attractorCenter = muzzleStagePos
            }
        }
    }
}
