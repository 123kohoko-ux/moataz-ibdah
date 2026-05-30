package com.example.data

import android.content.Context
import androidx.room.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@Entity(tableName = "patient_cases")
data class PatientCase(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val age: Int,
    val gender: String,
    val category: String, // "victim" (ضحية) or "manipulator" (متلاعب)
    val archetype: String, // e.g. "مراوغ نرجسي", "ضحية غازلايتنج"
    val clinicalDescription: String,
    val sessionTitle: String,
    val dialogueJson: String, // JSON array of DialogueTurn
    val analysis: String,
    val recommendations: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class DialogueTurn(
    val speaker: String, // "المعالج" or "المريض"
    val text: String,
    val tone: String? = null // e.g. "متوتر", "مراوغ", "باكٍ"
)

class DatabaseConverters {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val listType = Types.newParameterizedType(List::class.java, DialogueTurn::class.java)
    private val adapter = moshi.adapter<List<DialogueTurn>>(listType)

    @TypeConverter
    fun fromString(value: String): List<DialogueTurn>? {
        return try {
            adapter.fromJson(value)
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun listToString(list: List<DialogueTurn>?): String {
        return adapter.toJson(list ?: emptyList())
    }
}

@Dao
interface PatientDao {
    @Query("SELECT * FROM patient_cases ORDER BY createdAt DESC")
    suspend fun getAllCases(): List<PatientCase>

    @Query("SELECT * FROM patient_cases WHERE category = :category ORDER BY createdAt DESC")
    suspend fun getCasesByCategory(category: String): List<PatientCase>

    @Query("SELECT * FROM patient_cases WHERE name LIKE '%' || :searchQuery || '%' OR archetype LIKE '%' || :searchQuery || '%' OR clinicalDescription LIKE '%' || :searchQuery || '%'")
    suspend fun searchCases(searchQuery: String): List<PatientCase>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCase(patientCase: PatientCase): Long

    @Update
    suspend fun updateCase(patientCase: PatientCase)

    @Delete
    suspend fun deleteCase(patientCase: PatientCase)

    @Query("DELETE FROM patient_cases")
    suspend fun clearAll()
}

@Database(entities = [PatientCase::class], version = 1, exportSchema = false)
@TypeConverters(DatabaseConverters::class)
abstract class PatientDatabase : RoomDatabase() {
    abstract fun patientDao(): PatientDao

    companion object {
        @Volatile
        private var INSTANCE: PatientDatabase? = null

        fun getDatabase(context: Context): PatientDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PatientDatabase::class.java,
                    "psychology_clinic_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
