package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.CustomComponentRole
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.Wire
import com.example.model.WirePoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "local_circuits")
data class LocalCircuitEntity(
  @PrimaryKey val id: String,
  val title: String,
  val phaseSystem: String,
  val componentsJson: String,
  val wiresJson: String,
  val componentCount: Int,
  val wireCount: Int,
  val updatedAtMillis: Long,
  val cloudCircuitId: String? = null,
) {
  fun toPhaseSystem(): PhaseSystem =
    enumValues<PhaseSystem>().firstOrNull { it.name == phaseSystem } ?: PhaseSystem.THREE_PHASE_380V

  fun toPlacedComponents(): List<PlacedComponent> = runCatching {
    val arr = JSONArray(componentsJson)
    buildList {
      for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        val type = enumValues<ComponentType>().firstOrNull { it.name == o.optString("type") } ?: continue
        add(
          PlacedComponent(
            id = o.getString("id"),
            type = type,
            x = o.optDouble("x", 120.0).toFloat(),
            y = o.optDouble("y", 220.0).toFloat(),
            rotation = o.optInt("rotation", 0),
            label = o.optString("label", type.shortPrefix),
            isOn = o.optBoolean("activeOn", false),
            selectorPosition = o.optInt("selectorPos", 0),
            timerSeconds = o.optDouble("timerSec", 3.0).toFloat(),
            customDefId = o.optString("customDefId").takeIf { it.isNotBlank() },
          ),
        )
      }
    }
  }.getOrDefault(emptyList())

  fun toWires(): List<Wire> = runCatching {
    val arr = JSONArray(wiresJson)
    buildList {
      for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        val ptsArr = o.optJSONArray("waypoints")
        val pts = buildList {
          if (ptsArr != null) {
            for (j in 0 until ptsArr.length()) {
              val po = ptsArr.optJSONObject(j) ?: continue
              add(WirePoint(po.optDouble("x", 0.0).toFloat(), po.optDouble("y", 0.0).toFloat()))
            }
          }
        }
        add(
          Wire(
            id = o.getString("id"),
            fromComponentId = o.getString("fromCompId"),
            fromTerminalId = o.getString("fromTermId"),
            toComponentId = o.getString("toCompId"),
            toTerminalId = o.getString("toTermId"),
            colorHex = o.optLong("colorHex", 0xFFF21616L),
            isPeStripe = o.optBoolean("peStripe", false),
            waypoints = pts,
          ),
        )
      }
    }
  }.getOrDefault(emptyList())

  companion object {
    fun encodeComponents(components: List<PlacedComponent>): String {
      val arr = JSONArray()
      components.forEach { c ->
        arr.put(
          JSONObject().apply {
            put("id", c.id)
            put("type", c.type.name)
            put("x", c.x.toDouble())
            put("y", c.y.toDouble())
            put("rotation", c.rotation)
            put("label", c.label)
            put("activeOn", c.isOn)
            put("selectorPos", c.selectorPosition)
            put("timerSec", c.timerSeconds.toDouble())
            if (!c.customDefId.isNullOrBlank()) {
              put("customDefId", c.customDefId)
            }
          },
        )
      }
      return arr.toString()
    }

    fun encodeWires(wires: List<Wire>): String {
      val arr = JSONArray()
      wires.forEach { w ->
        arr.put(
          JSONObject().apply {
            put("id", w.id)
            put("fromCompId", w.fromComponentId)
            put("fromTermId", w.fromTerminalId)
            put("toCompId", w.toComponentId)
            put("toTermId", w.toTerminalId)
            put("colorHex", w.colorHex)
            put("peStripe", w.isPeStripe)
            val ptsArr = JSONArray()
            w.waypoints.take(24).forEach { pt ->
              ptsArr.put(JSONObject().apply {
                put("x", pt.x.toDouble())
                put("y", pt.y.toDouble())
              })
            }
            put("waypoints", ptsArr)
          },
        )
      }
      return arr.toString()
    }
  }
}

@Dao
interface LocalCircuitDao {
  @Query("SELECT * FROM local_circuits ORDER BY updatedAtMillis DESC")
  fun observeAll(): Flow<List<LocalCircuitEntity>>

  @Query("SELECT * FROM local_circuits WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): LocalCircuitEntity?

  @Query("SELECT * FROM local_circuits WHERE cloudCircuitId IS NULL ORDER BY updatedAtMillis ASC")
  suspend fun getUnsynced(): List<LocalCircuitEntity>

  @Query("UPDATE local_circuits SET cloudCircuitId = :cloudId WHERE id = :localId")
  suspend fun linkCloudId(localId: String, cloudId: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: LocalCircuitEntity)

  @Query("DELETE FROM local_circuits WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Entity(tableName = "custom_components")
data class CustomComponentEntity(
  @PrimaryKey val id: String,
  val displayName: String,
  val modelLabel: String,
  val shortPrefix: String,
  val role: String,
  val description: String,
  val widthDp: Float,
  val heightDp: Float,
  val imagePath: String,
  val terminalsJson: String,
  val coilPinA: String?,
  val coilPinB: String?,
  val idleLinksJson: String,
  val activeLinksJson: String,
  val timerSecondsDefault: Float,
  val createdAtMillis: Long,
) {
  fun toDomain(): CustomComponentDef = CustomComponentDef(
    id = id,
    displayName = displayName,
    modelLabel = modelLabel,
    shortPrefix = shortPrefix,
    role = enumValues<CustomComponentRole>().firstOrNull { it.name == role } ?: CustomComponentRole.PASS_THROUGH,
    description = description,
    widthDp = widthDp,
    heightDp = heightDp,
    imagePath = imagePath,
    terminals = CustomComponentDef.decodeTerminalsJson(terminalsJson),
    coilPinA = coilPinA?.takeIf { it.isNotBlank() },
    coilPinB = coilPinB?.takeIf { it.isNotBlank() },
    idleLinks = CustomComponentDef.decodeLinksJson(idleLinksJson),
    activeLinks = CustomComponentDef.decodeLinksJson(activeLinksJson),
    timerSecondsDefault = timerSecondsDefault,
    createdAtMillis = createdAtMillis,
  )

  companion object {
    fun fromDomain(def: CustomComponentDef): CustomComponentEntity = CustomComponentEntity(
      id = def.id,
      displayName = def.displayName,
      modelLabel = def.modelLabel,
      shortPrefix = def.shortPrefix,
      role = def.role.name,
      description = def.description,
      widthDp = def.widthDp,
      heightDp = def.heightDp,
      imagePath = def.imagePath,
      terminalsJson = def.encodeTerminalsJson(),
      coilPinA = def.coilPinA,
      coilPinB = def.coilPinB,
      idleLinksJson = def.encodeLinksJson(def.idleLinks),
      activeLinksJson = def.encodeLinksJson(def.activeLinks),
      timerSecondsDefault = def.timerSecondsDefault,
      createdAtMillis = def.createdAtMillis,
    )
  }
}

@Dao
interface CustomComponentDao {
  @Query("SELECT * FROM custom_components ORDER BY createdAtMillis DESC")
  fun observeAll(): Flow<List<CustomComponentEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: CustomComponentEntity)

  @Query("DELETE FROM custom_components WHERE id = :id")
  suspend fun deleteById(id: String)
}

private val MIGRATION_2_3 = object : Migration(2, 3) {
  override fun migrate(db: SupportSQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS custom_components (
        id TEXT NOT NULL PRIMARY KEY,
        displayName TEXT NOT NULL,
        modelLabel TEXT NOT NULL,
        shortPrefix TEXT NOT NULL,
        role TEXT NOT NULL,
        description TEXT NOT NULL,
        widthDp REAL NOT NULL,
        heightDp REAL NOT NULL,
        imagePath TEXT NOT NULL,
        terminalsJson TEXT NOT NULL,
        coilPinA TEXT,
        coilPinB TEXT,
        idleLinksJson TEXT NOT NULL,
        activeLinksJson TEXT NOT NULL,
        timerSecondsDefault REAL NOT NULL,
        createdAtMillis INTEGER NOT NULL
      )
      """.trimIndent(),
    )
  }
}

@Database(
  entities = [LocalCircuitEntity::class, CustomComponentEntity::class],
  version = 3,
  exportSchema = false,
)
abstract class SimulubDatabase : RoomDatabase() {
  abstract fun localCircuitDao(): LocalCircuitDao
  abstract fun customComponentDao(): CustomComponentDao

  companion object {
    @Volatile
    private var INSTANCE: SimulubDatabase? = null

    fun getInstance(context: Context): SimulubDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          SimulubDatabase::class.java,
          "simulub_local.db",
        ).addMigrations(MIGRATION_2_3)
          .fallbackToDestructiveMigration(true)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}

class LocalCircuitRepository(
  private val dao: LocalCircuitDao,
  private val customDao: CustomComponentDao? = null,
) {
  val localCircuits: Flow<List<LocalCircuitEntity>> = dao.observeAll()

  val customComponents: Flow<List<CustomComponentDef>>? =
    customDao?.observeAll()?.map { list -> list.map { it.toDomain() } }

  suspend fun saveCustomComponent(def: CustomComponentDef) {
    customDao?.upsert(CustomComponentEntity.fromDomain(def))
  }

  suspend fun deleteCustomComponent(id: String) {
    customDao?.deleteById(id)
  }

  suspend fun getUnsyncedCircuits(): List<LocalCircuitEntity> = dao.getUnsynced()

  suspend fun linkCloudId(localId: String, cloudId: String) {
    dao.linkCloudId(localId, cloudId)
  }

  suspend fun saveLocalCircuit(
    id: String,
    title: String,
    phaseSystem: PhaseSystem,
    components: List<PlacedComponent>,
    wires: List<Wire>,
    cloudCircuitId: String? = null,
  ) {
    val existingCloudId = cloudCircuitId ?: dao.getById(id)?.cloudCircuitId
    val entity = LocalCircuitEntity(
      id = id,
      title = title.trim().ifBlank { "Untitled Circuit" }.take(80),
      phaseSystem = phaseSystem.name,
      componentsJson = LocalCircuitEntity.encodeComponents(components),
      wiresJson = LocalCircuitEntity.encodeWires(wires),
      componentCount = components.size,
      wireCount = wires.size,
      updatedAtMillis = System.currentTimeMillis(),
      cloudCircuitId = existingCloudId,
    )
    dao.upsert(entity)
  }

  suspend fun deleteLocalCircuit(id: String) {
    dao.deleteById(id)
  }
}
