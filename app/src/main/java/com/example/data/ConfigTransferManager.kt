package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object ConfigTransferManager {

    private const val TYPE_PROFILE = "jantick_profile"
    private const val TYPE_CHECKLISTS = "jantick_checklists"
    private const val FORMAT_VERSION = 1

    private val fileDateFormatter = SimpleDateFormat("yyyyMMdd", Locale.getDefault())

    fun suggestedProfileFileName(profile: SchoolProfileEntity): String {
        val slug = profile.schoolName
            .lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(24)
            .ifEmpty { "school" }
        return "jantick_profile_${slug}.json"
    }

    fun suggestedChecklistsFileName(profile: SchoolProfileEntity): String {
        val slug = profile.schoolName
            .lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(20)
            .ifEmpty { "school" }
        val stamp = fileDateFormatter.format(Date())
        return "jantick_checklists_${slug}_${stamp}.json"
    }

    fun serializeProfile(profile: SchoolProfileEntity): String {
        return JSONObject().apply {
            put("type", TYPE_PROFILE)
            put("version", FORMAT_VERSION)
            put("exportedAtMillis", System.currentTimeMillis())
            put("schoolName", profile.schoolName)
            put("custodianName", profile.custodianName)
            put("campusLabel", profile.campusLabel)
        }.toString(2)
    }

    fun parseProfile(jsonText: String): Result<SchoolProfileEntity> {
        return runCatching {
            val root = JSONObject(jsonText)
            val fileType = root.optString("type")
            if (fileType == TYPE_CHECKLISTS) {
                throw IllegalArgumentException("This file contains checklists, not a school profile.")
            }
            if (fileType != TYPE_PROFILE) {
                throw IllegalArgumentException("Invalid profile file format.")
            }
            val schoolName = root.optString("schoolName").trim()
            val custodianName = root.optString("custodianName").trim()
            val campusLabel = root.optString("campusLabel").trim()
            if (schoolName.isEmpty() && custodianName.isEmpty() && campusLabel.isEmpty()) {
                throw IllegalArgumentException("Profile file has no school or custodian details.")
            }
            SchoolProfileEntity(
                id = 1,
                schoolName = schoolName.ifEmpty { "School Building" },
                custodianName = custodianName.ifEmpty { "Custodian" },
                campusLabel = campusLabel.ifEmpty { "Main Campus" }
            )
        }
    }

    fun serializeChecklists(templatesByFrequency: Map<ChecklistFrequency, List<ChecklistTemplateEntity>>): String {
        val templatesObj = JSONObject()
        ChecklistFrequency.entries.forEach { freq ->
            val arr = JSONArray()
            val items = templatesByFrequency[freq].orEmpty().sortedBy { it.sortOrder }
            items.forEachIndexed { index, item ->
                arr.put(
                    JSONObject().apply {
                        put("zone", item.zone)
                        put("title", item.title)
                        put("sortOrder", index)
                    }
                )
            }
            templatesObj.put(freq.name, arr)
        }

        return JSONObject().apply {
            put("type", TYPE_CHECKLISTS)
            put("version", FORMAT_VERSION)
            put("exportedAtMillis", System.currentTimeMillis())
            put("templates", templatesObj)
        }.toString(2)
    }

    fun parseChecklists(jsonText: String): Result<Map<ChecklistFrequency, List<SeedTask>>> {
        return runCatching {
            val root = JSONObject(jsonText)
            val fileType = root.optString("type")
            if (fileType == TYPE_PROFILE) {
                throw IllegalArgumentException("This file is a school profile, not a checklists file.")
            }
            if (fileType != TYPE_CHECKLISTS) {
                throw IllegalArgumentException("Invalid checklists file format.")
            }
            val templatesObj = root.optJSONObject("templates")
                ?: throw IllegalArgumentException("Checklists file is missing template data.")

            val parsed = linkedMapOf<ChecklistFrequency, List<SeedTask>>()
            ChecklistFrequency.entries.forEach { freq ->
                if (templatesObj.has(freq.name)) {
                    val arr = templatesObj.optJSONArray(freq.name)
                        ?: throw IllegalArgumentException("Invalid list for ${freq.displayName}.")
                    val tasks = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val title = obj.optString("title").trim()
                            if (title.isNotEmpty()) {
                                val zone = obj.optString("zone").trim().ifEmpty { "General" }
                                add(SeedTask(zone = zone, title = title))
                            }
                        }
                    }
                    parsed[freq] = tasks
                }
            }

            if (parsed.isEmpty()) {
                throw IllegalArgumentException("No checklist schedules found in file.")
            }
            parsed
        }
    }

    suspend fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } != null
            }.getOrDefault(false)
        }

    suspend fun readTextFromUri(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                }
            }.getOrNull()
        }

    suspend fun createShareFile(context: Context, fileName: String, content: String): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            file
        }

    fun shareJsonFile(context: Context, file: File, chooserTitle: String, subject: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
