package app.morphe.patches.googlephotos.misc.backup

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.googlephotos.misc.extension.sharedExtensionPatch
import app.morphe.patches.googlephotos.misc.features.MfyCreationMixinFingerprint
import app.morphe.patches.googlephotos.misc.features.MfySectionDelegateFingerprint
import app.morphe.patches.googlephotos.misc.features.SaveCreationMixinFingerprint
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.util.cloneMutable
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import app.morphe.util.indexOfFirstInstructionOrThrow
import app.morphe.util.indexOfFirstStringInstructionOrThrow
import app.morphe.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.util.logging.Logger

internal val dcimAndBackupControlPatch = bytecodePatch {
    dependsOn(sharedExtensionPatch)

    execute {
        // =========================================================================
        // 1. DCIM Folders Backup Control
        // =========================================================================
        val method = InCameraFolderSetterFingerprint.methodOrNull
        if (method != null) {
            val classDef = mutableClassDefBy(method.definingClass)

            // Find the filepath field name and descriptor type
            var filepathFieldName: String? = null
            var filepathFieldType: String? = null

            classDef.methods.forEach { m ->
                if (m.implementation?.instructions?.any {
                        it.getReference<StringReference>()?.string == "Null filepath"
                    } == true) {
                    m.implementation!!.instructions.forEach { instr ->
                        if (instr.opcode == Opcode.IPUT_OBJECT) {
                            val fieldRef = instr.getReference<FieldReference>()!!
                            filepathFieldName = fieldRef.name
                            filepathFieldType = fieldRef.type
                        }
                    }
                }
            }

            if (filepathFieldName != null && filepathFieldType != null) {
                val N = method.implementation!!.registerCount
                val isOptional = filepathFieldType.contains("Optional")

                val patchInstructions = buildList {
                    add("iget-object v$N, p0, ${classDef.type}->$filepathFieldName:$filepathFieldType")
                    add("if-eqz v$N, :cond_skip")
                    if (isOptional) {
                        add("invoke-virtual {v$N}, $filepathFieldType->isPresent()Z")
                        add("move-result v${N+1}")
                        add("if-eqz v${N+1}, :cond_skip")
                        add("invoke-virtual {v$N}, $filepathFieldType->get()Ljava/lang/Object;")
                        add("move-result-object v$N")
                    }
                    add("check-cast v$N, Ljava/lang/String;")
                    add("sget-object v${N+1}, Ljava/util/Locale;->US:Ljava/util/Locale;")
                    add("invoke-virtual {v$N, v${N+1}}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;")
                    add("move-result-object v$N")
                    add("const-string v${N+1}, \"/dcim/\"")
                    add("invoke-virtual {v$N, v${N+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                    add("move-result v${N+1}")
                    add("if-eqz v${N+1}, :cond_skip")
                    add("const-string v${N+1}, \"/camera\"")
                    add("invoke-virtual {v$N, v${N+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                    add("move-result v${N+1}")
                    add("if-nez v${N+1}, :cond_skip")
                    add("const-string v${N+1}, \"/100\"")
                    add("invoke-virtual {v$N, v${N+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                    add("move-result v${N+1}")
                    add("if-nez v${N+1}, :cond_skip")
                    add("const-string v${N+1}, \"/dcim\"")
                    add("invoke-virtual {v$N, v${N+1}}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z")
                    add("move-result v$N")
                    add("if-nez v$N, :cond_skip")
                    add("const/4 p1, 0")
                    add(":cond_skip")
                }

                val clonedMethod = method.cloneMutable(
                    additionalRegisters = 5
                )

                clonedMethod.addInstructions(0, patchInstructions.joinToString("\n"))

                classDef.methods.apply {
                    remove(method)
                    add(clonedMethod)
                }
            } else {
                throw PatchException("Could not find filepath field in Modern InCameraFolder class.")
            }
        }

        // 2. Patch the legacy DCIM check method
        val legacyMethod = LegacyDCIMCheckFingerprint.methodOrNull
        if (legacyMethod != null) {
            val legacyClassDef = mutableClassDefBy(legacyMethod.definingClass)

            val isStatic = AccessFlags.STATIC.isSet(legacyMethod.accessFlags)
            val pathRegister = if (isStatic) "p0" else "p1"

            val legacyN = legacyMethod.implementation!!.registerCount
            val legacyPatchInstructions = buildList {
                add("if-eqz $pathRegister, :cond_skip")
                add("move-object v$legacyN, $pathRegister")
                add("sget-object v${legacyN+1}, Ljava/util/Locale;->US:Ljava/util/Locale;")
                add("invoke-virtual {v$legacyN, v${legacyN+1}}, Ljava/lang/String;->toLowerCase(Ljava/util/Locale;)Ljava/lang/String;")
                add("move-result-object v$legacyN")
                add("const-string v${legacyN+1}, \"/dcim/\"")
                add("invoke-virtual {v$legacyN, v${legacyN+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                add("move-result v${legacyN+1}")
                add("if-eqz v${legacyN+1}, :cond_skip")
                add("const-string v${legacyN+1}, \"/camera\"")
                add("invoke-virtual {v$legacyN, v${legacyN+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                add("move-result v${legacyN+1}")
                add("if-nez v${legacyN+1}, :cond_skip")
                add("const-string v${legacyN+1}, \"/100\"")
                add("invoke-virtual {v$legacyN, v${legacyN+1}}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z")
                add("move-result v${legacyN+1}")
                add("if-nez v${legacyN+1}, :cond_skip")
                add("const-string v${legacyN+1}, \"/dcim\"")
                add("invoke-virtual {v$legacyN, v${legacyN+1}}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z")
                add("move-result v$legacyN")
                add("if-nez v$legacyN, :cond_skip")
                add("const/4 v$legacyN, 0")
                add("return v$legacyN")
                add(":cond_skip")
            }

            val clonedLegacyMethod = legacyMethod.cloneMutable(
                additionalRegisters = 4
            )

            clonedLegacyMethod.addInstructions(0, legacyPatchInstructions.joinToString("\n"))

            legacyClassDef.methods.apply {
                remove(legacyMethod)
                add(clonedLegacyMethod)
            }
        }

        // 3. Make BackupNotificationManager safe from null-pointer crashes during sync scheduling
        val backupNotificationClinit = BackupNotificationManagerFingerprint.methodOrNull
        if (backupNotificationClinit != null) {
            val classDef = mutableClassDefBy(backupNotificationClinit.definingClass)
            val methodB = classDef.methods.firstOrNull { it.name == "b" }
            if (methodB != null) {
                classDef.findMutableMethodOf(methodB).addInstructions(0, "return-void")
            }
        }

        // 4. Decouple backup query from in_camera_folder so Camera photos do not auto-upload by default
        val backupQueryMethod = BackupEligibilityQueryFingerprint.methodOrNull
        if (backupQueryMethod != null) {
            val queryClassDef = mutableClassDefBy(backupQueryMethod.definingClass)
            val mutableQueryMethod = queryClassDef.findMutableMethodOf(backupQueryMethod)

            val stringIndex = mutableQueryMethod.indexOfFirstStringInstructionOrThrow(" OR backup_folders.bucket_id IS NOT NULL ")
            val moveResultInstr = mutableQueryMethod.getInstruction(stringIndex - 1) as OneRegisterInstruction
            val folderCondRegister = moveResultInstr.registerA

            mutableQueryMethod.addInstruction(
                stringIndex,
                "const-string v$folderCondRegister, \"\""
            )

            // Hook for "Upload photos only" (controlled by Morphe Settings -> Backup & Storage)
            val implementation = mutableQueryMethod.implementation
            if (implementation != null) {
                // Exit hook: wrap finished WHERE clause through PhotosOnlyBackupFilter
                val instructions = implementation.instructions.toList()
                val returnIndex = instructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
                if (returnIndex != -1) {
                    val returnRegister = (instructions[returnIndex] as OneRegisterInstruction).registerA
                    mutableQueryMethod.addInstructions(
                        returnIndex,
                        """
                        invoke-static { v$returnRegister }, Lapp/morphe/extension/shared/patches/PhotosOnlyBackupFilter;->applyPhotosOnlyFilter(Ljava/lang/String;)Ljava/lang/String;
                        move-result-object v$returnRegister
                        """.trimIndent(),
                    )
                }

                // Entry hook: pass table mapping (first parameter) to PhotosOnlyBackupFilter.
                // The method allocates 36 registers so parameters live at v30-v35 (out of range for invoke-* 35c).
                // We move the parameter into v0 (which is immediately overwritten by instruction 0 in stock code).
                val isStatic = AccessFlags.STATIC.isSet(mutableQueryMethod.accessFlags)
                var parameterRegisterCount = if (isStatic) 0 else 1
                for (type in mutableQueryMethod.parameterTypes) {
                    parameterRegisterCount += if (type == "J" || type == "D") 2 else 1
                }
                val firstParameterRegister = implementation.registerCount - parameterRegisterCount +
                    if (isStatic) 0 else 1
                mutableQueryMethod.addInstructions(
                    0,
                    """
                    move-object/from16 v0, v$firstParameterRegister
                    invoke-static { v0 }, Lapp/morphe/extension/shared/patches/PhotosOnlyBackupFilter;->onBackupQueryStart(Ljava/lang/Object;)V
                    """.trimIndent(),
                )
            }
        }

        // 5. Fix overlay badge so un-backed camera photos display the cloud-off (not uploaded) badge
        val uploadStatusClassDef = UploadStatusModelViewModelFingerprint.methodOrNull?.let { mutableClassDefBy(it.definingClass) }
        if (uploadStatusClassDef != null) {
            val badgeMethod = uploadStatusClassDef.methods.firstOrNull {
                it.parameterTypes.size == 3 && it.parameterTypes[1] == "Z"
            }
            if (badgeMethod != null) {
                val mutableBadgeMethod = uploadStatusClassDef.findMutableMethodOf(badgeMethod)
                val instructions = badgeMethod.implementation?.instructions?.toList() ?: emptyList()

                // Resolve status enum type from return type constructor: <init>(StatusEnum, D)
                val statusEnumType = instructions.filterIsInstance<ReferenceInstruction>()
                    .mapNotNull { it.reference as? MethodReference }
                    .firstOrNull {
                        it.name == "<init>" &&
                        it.definingClass == badgeMethod.returnType &&
                        it.parameterTypes.size == 2 &&
                        it.parameterTypes[1] == "D"
                    }?.parameterTypes?.firstOrNull()

                // Find status enum reference with field "g" (NOT_UPLOADED / cloud-off badge)
                val statusGRef = instructions.filterIsInstance<ReferenceInstruction>()
                    .mapNotNull { it.reference as? FieldReference }
                    .firstOrNull {
                        it.name == "g" &&
                        (statusEnumType == null || it.type == statusEnumType) &&
                        it.type == it.definingClass
                    }

                if (statusGRef != null) {
                    val statusSgetIndices = mutableListOf<Int>()
                    for (idx in instructions.indices) {
                        val instr = instructions[idx]
                        if (instr.opcode == Opcode.SGET_OBJECT) {
                            val ref = (instr as? ReferenceInstruction)?.reference as? FieldReference
                            if (ref != null && ref.type == statusGRef.type) {
                                statusSgetIndices.add(idx)
                            }
                        }
                    }

                    // The second-to-last SGET of the status enum is index 124/149 (stock loads QUEUED when account backup is enabled and status is NONE)
                    if (statusSgetIndices.size >= 2) {
                        val targetIdx = statusSgetIndices[statusSgetIndices.size - 2]
                        val targetInstr = instructions[targetIdx] as OneRegisterInstruction
                        val reg = targetInstr.registerA
                        mutableBadgeMethod.replaceInstruction(
                            targetIdx,
                            "sget-object v$reg, ${statusGRef.definingClass}->${statusGRef.name}:${statusGRef.type}"
                        )
                    }
                }
            }
        }

        // =========================================================================
        // 2. Local Creation Downloader
        // =========================================================================
        var patchedSaveMixin = false
        var patchedMfyMixin = false

        val saveMixinClassDef = SaveCreationMixinFingerprint.methodOrNull?.let { mutableClassDefBy(it.definingClass) }
        if (saveMixinClassDef != null) {
            val saveMethod = saveMixinClassDef.methods.find { m ->
                m.returnType == "Z" &&
                m.parameterTypes.size == 2 &&
                m.implementation?.instructions?.any { instruction ->
                    (instruction.opcode == Opcode.CONST_STRING || instruction.opcode == Opcode.CONST_STRING_JUMBO) &&
                    ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string == "SavePendingItemsOptimisticTask"
                } == true
            }

            if (saveMethod != null) {
                val mutableMethod = saveMixinClassDef.findMutableMethodOf(saveMethod)
                mutableMethod.addInstructions(
                    0,
                    """
                    invoke-static { p0, p1 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->onSaveRequested(Ljava/lang/Object;Ljava/lang/Object;)Z
                    move-result v0
                    if-eqz v0, :cond_morphe_fallback
                    const/4 v0, 0x1
                    return v0
                    :cond_morphe_fallback
                    """.trimIndent(),
                )

                val isSavedMethod = saveMixinClassDef.methods.find { m ->
                    m.returnType == "Z" && m.parameterTypes.size == 1
                }
                if (isSavedMethod != null) {
                    val mutableIsSavedMethod = saveMixinClassDef.findMutableMethodOf(isSavedMethod)
                    mutableIsSavedMethod.addInstructions(
                        0,
                        """
                        invoke-static { p1 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->isCreationSaved(Ljava/lang/Object;)Z
                        move-result v0
                        if-eqz v0, :cond_orig_is_saved
                        const/4 v0, 0x1
                        return v0
                        :cond_orig_is_saved
                        """.trimIndent(),
                    )
                }

                patchedSaveMixin = true
            }
        }

        val mfyMixinClassDef = MfyCreationMixinFingerprint.methodOrNull?.let { mutableClassDefBy(it.definingClass) }
        if (mfyMixinClassDef != null) {
            val mfySaveMethod = mfyMixinClassDef.methods.find { m ->
                m.returnType == "V" &&
                m.parameterTypes.size == 3 &&
                m.parameterTypes[1] == "Ljava/lang/String;" &&
                m.parameterTypes[2] == "Z"
            }
            if (mfySaveMethod != null) {
                val mutableMethod = mfyMixinClassDef.findMutableMethodOf(mfySaveMethod)
                mutableMethod.addInstructions(
                    0,
                    """
                    invoke-static/range { p0 .. p2 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->onMfySaveRequested(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Z
                    move-result v0
                    if-eqz v0, :cond_orig_mfy
                    return-void
                    :cond_orig_mfy
                    """.trimIndent(),
                )
                patchedMfyMixin = true
            }

            val bindMethod = mfyMixinClassDef.methods.find { m ->
                m.name == "gc" || (m.parameterTypes.size == 3 && m.parameterTypes[0] == "Landroid/content/Context;" && m.parameterTypes[2] == "Landroid/os/Bundle;")
            }
            if (bindMethod != null) {
                val mutableBindMethod = mfyMixinClassDef.findMutableMethodOf(bindMethod)
                mutableBindMethod.addInstructions(
                    0,
                    """
                    invoke-static { p0 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->onMfyMixinBound(Ljava/lang/Object;)V
                    """.trimIndent(),
                )
            }
        }

        val delegateClassDef = MfySectionDelegateFingerprint.methodOrNull?.let { mutableClassDefBy(it.definingClass) }
        if (delegateClassDef != null) {
            val cardMethod = delegateClassDef.methods.find { m ->
                m.parameterTypes.size == 2 &&
                m.parameterTypes[0] == "Ljava/lang/String;" &&
                m.returnType != "V" &&
                m.returnType != "Z"
            }
            if (cardMethod != null) {
                val mutableCardMethod = delegateClassDef.findMutableMethodOf(cardMethod)
                mutableCardMethod.addInstructions(
                    0,
                    """
                    invoke-static/range { p0 .. p2 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->shouldFilterMfyCard(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/Object;)Z
                    move-result v0
                    if-eqz v0, :cond_proceed_q
                    const/4 v0, 0
                    return-object v0
                    :cond_proceed_q
                    """.trimIndent(),
                )
            }
        }

        // 3. Fix Create tab save ClassCastException & dynamically bind MFY status classes
        var resolvedStatusIfaceType: String? = null
        val createItemMethod = CreateItemUpdateFingerprint.methodOrNull
        if (createItemMethod != null) {
            val createItemClassDef = mutableClassDefBy(createItemMethod.definingClass)
            val mutableMethod = createItemClassDef.findMutableMethodOf(createItemMethod)
            val instructions = createItemMethod.implementation?.instructions?.toList() ?: emptyList()

            // Identify the exact status interface & Saved status singleton structurally:
            // CHECK_CAST <Iface> -> INSTANCE_OF <Saved> paired with CHECK_CAST <Iface> -> IGET_OBJECT <Tile>-><f>:<Iface>
            val castToInstPairs = mutableMapOf<String, Pair<Int, String>>()
            for (idx in 0 until instructions.size - 1) {
                val curr = instructions[idx]
                val next = instructions[idx + 1]
                if (curr.opcode == Opcode.CHECK_CAST && next.opcode == Opcode.INSTANCE_OF) {
                    val castType = ((curr as? ReferenceInstruction)?.reference as? TypeReference)?.type
                    val instType = ((next as? ReferenceInstruction)?.reference as? TypeReference)?.type
                    if (castType != null && instType != null && castType != instType &&
                        !castType.startsWith("Ljava/") && !castType.startsWith("Landroid/")
                    ) {
                        castToInstPairs.putIfAbsent(castType, idx to instType)
                    }
                }
            }

            var resolvedSavedType: String? = null
            var checkCast1Idx = -1
            var checkCast2Idx = -1
            for (idx in 0 until instructions.size - 1) {
                val curr = instructions[idx]
                val next = instructions[idx + 1]
                if (curr.opcode == Opcode.CHECK_CAST && next.opcode == Opcode.IGET_OBJECT) {
                    val castType = ((curr as? ReferenceInstruction)?.reference as? TypeReference)?.type
                    val fieldRef = (next as? ReferenceInstruction)?.reference as? FieldReference
                    if (castType != null && fieldRef != null && castType == fieldRef.type && castType in castToInstPairs) {
                        resolvedStatusIfaceType = castType
                        val (idx1, savedType) = castToInstPairs[castType]!!
                        checkCast1Idx = idx1
                        resolvedSavedType = savedType
                        checkCast2Idx = idx
                        break
                    }
                }
            }

            if (checkCast1Idx != -1) {
                mutableMethod.replaceInstruction(checkCast1Idx, "nop")
            }

            if (checkCast2Idx != -1) {
                val updatedInstructions = mutableMethod.implementation!!.instructions.toList()
                val curr = updatedInstructions[checkCast2Idx]
                val next = updatedInstructions[checkCast2Idx + 1]
                if (curr.opcode == Opcode.CHECK_CAST && next.opcode == Opcode.IGET_OBJECT) {
                    val castInstr = curr as OneRegisterInstruction
                    val targetReg = castInstr.registerA
                    val nextInstr = next as TwoRegisterInstruction
                    val itemReg = nextInstr.registerB
                    mutableMethod.removeInstruction(checkCast2Idx)
                    mutableMethod.addInstructions(
                        checkCast2Idx,
                        """
                        invoke-static { v$targetReg, v$itemReg }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->safeSlm(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object v$targetReg
                        """.trimIndent(),
                    )
                }
            }

            // Bind status interface, Saved singleton, and Saving singleton into LocalCreationDownloader
            if (resolvedStatusIfaceType != null && resolvedSavedType != null) {
                val toJavaName: (String) -> String = { desc ->
                    desc.removePrefix("L").removeSuffix(";").replace('/', '.')
                }
                val savedFieldName = classDefByOrNull(resolvedSavedType)?.fields?.firstOrNull { f ->
                    AccessFlags.STATIC.isSet(f.accessFlags) && f.type == resolvedSavedType
                }?.name

                var resolvedSavingType: String? = null
                var savingFieldName: String? = null
                classDefForEach { cd ->
                    if (resolvedSavingType != null) return@classDefForEach
                    if (cd.type != resolvedSavedType && resolvedStatusIfaceType in cd.interfaces) {
                        val singletonField = cd.fields.firstOrNull { f ->
                            AccessFlags.STATIC.isSet(f.accessFlags) && f.type == cd.type
                        }
                        if (singletonField != null) {
                            resolvedSavingType = cd.type
                            savingFieldName = singletonField.name
                        }
                    }
                }

                val downloaderClass = mutableClassDefBy("Lapp/morphe/extension/shared/patches/LocalCreationDownloader;")
                fun bindCreation(getter: String, value: String?) {
                    if (!value.isNullOrEmpty()) {
                        downloaderClass.methods.firstOrNull { it.name == getter }?.returnEarly(value)
                    }
                }
                bindCreation("getBoundStatusInterfaceClass", toJavaName(resolvedStatusIfaceType!!))
                bindCreation("getBoundSavedStatusClass", toJavaName(resolvedSavedType!!))
                bindCreation("getBoundSavedStatusField", savedFieldName)
                bindCreation("getBoundSavingStatusClass", resolvedSavingType?.let(toJavaName))
                bindCreation("getBoundSavingStatusField", savingFieldName)

                Logger.getLogger("DCIMAndBackupControl").info(
                    "Bound LocalCreationDownloader status symbols (iface=$resolvedStatusIfaceType, saved=$resolvedSavedType#$savedFieldName, saving=$resolvedSavingType#$savingFieldName)",
                )
            }
        }

        // =========================================================================
        // 4. Device Folders Camera Listing & Independent Toggle Control
        // =========================================================================

        // 6. Include Camera folder in "Back up device folders" screen by NOP'ing ztw.k(false) in amty.a
        val deviceFoldersSettingsQueryMethod = DeviceFoldersSettingsQueryFingerprint.methodOrNull
        if (deviceFoldersSettingsQueryMethod != null) {
            val amtyClassDef = mutableClassDefBy(deviceFoldersSettingsQueryMethod.definingClass)
            val mutableAmtyMethod = amtyClassDef.findMutableMethodOf(deviceFoldersSettingsQueryMethod)
            val instructions = deviceFoldersSettingsQueryMethod.implementation?.instructions?.toList() ?: emptyList()
            for (idx in instructions.indices) {
                val ins = instructions[idx]
                if (ins is ReferenceInstruction) {
                    val mr = ins.reference as? MethodReference
                    if (mr != null && mr.parameterTypes.size == 1 && mr.parameterTypes[0] == "Z") {
                        mutableAmtyMethod.replaceInstruction(idx, "nop")
                        break
                    }
                }
            }
        }

        // 7. Make Camera folder feature independent and assignable to backup_folders
        val featureMethod = InCameraFolderFeatureFingerprint.methodOrNull
        if (featureMethod != null) {
            val featureClassDef = mutableClassDefBy(featureMethod.definingClass)

            // Patch <init>(Integer, Z)
            val ctorMethod = featureClassDef.methods.find {
                it.name == "<init>" && it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == "Ljava/lang/Integer;" && it.parameterTypes[1] == "Z"
            }
            if (ctorMethod != null) {
                val mutableCtor = featureClassDef.findMutableMethodOf(ctorMethod)
                mutableCtor.addInstructions(
                    1,
                    """
                    invoke-static { p1 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->resolveBucketId(Ljava/lang/Integer;)Ljava/lang/Integer;
                    move-result-object p1
                    const/4 p2, 0
                    """.trimIndent()
                )
            }

            // Patch <init>(Parcel)
            val parcelCtorMethod = featureClassDef.methods.find {
                it.name == "<init>" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == "Landroid/os/Parcel;"
            }
            if (parcelCtorMethod != null) {
                val mutableParcelCtor = featureClassDef.findMutableMethodOf(parcelCtorMethod)
                val instructions = parcelCtorMethod.implementation?.instructions?.toList() ?: emptyList()
                for (idx in instructions.indices) {
                    val ins = instructions[idx]
                    if (ins.opcode == Opcode.IPUT_BOOLEAN) {
                        val ref = (ins as? ReferenceInstruction)?.reference as? FieldReference
                        if (ref != null && ref.name == "a") {
                            val reg = (ins as OneRegisterInstruction).registerA
                            mutableParcelCtor.addInstruction(idx, "const/4 v$reg, 0")
                            break
                        }
                    }
                }
            }

            // Patch a()I to return resolveBucketIdInt(b) cleanly without branches
            val mutableMethodA = featureClassDef.findMutableMethodOf(featureMethod)
            val instrCount = mutableMethodA.implementation!!.instructions.toList().size
            for (i in (instrCount - 1) downTo 0) {
                mutableMethodA.removeInstruction(i)
            }
            mutableMethodA.addInstructions(
                0,
                """
                iget-object v0, p0, ${featureClassDef.type}->b:Ljava/lang/Integer;
                invoke-static { v0 }, Lapp/morphe/extension/shared/patches/LocalCreationDownloader;->resolveBucketIdInt(Ljava/lang/Integer;)I
                move-result v0
                return v0
                """.trimIndent()
            )
        }

        // 8. Prevent NoWhenBranchMatchedException in Create tab button renderer
        val buttonTextMethod = resolvedStatusIfaceType?.let { createItemButtonTextFingerprint(it).methodOrNull }
        if (buttonTextMethod != null) {
            val classDef = mutableClassDefBy(buttonTextMethod.definingClass)
            val mutableMethod = classDef.findMutableMethodOf(buttonTextMethod)
            val instructions = buttonTextMethod.implementation?.instructions?.toList() ?: emptyList()
            for (idx in 0 until instructions.size - 2) {
                val ins = instructions[idx]
                val next1 = instructions[idx + 1]
                val next2 = instructions[idx + 2]
                if (ins.opcode == Opcode.NEW_INSTANCE &&
                    next1.opcode == Opcode.INVOKE_DIRECT &&
                    next2.opcode == Opcode.THROW
                ) {
                    val typeRef = (ins as? ReferenceInstruction)?.reference as? TypeReference
                    val initRef = (next1 as? ReferenceInstruction)?.reference as? MethodReference
                    val exClass = typeRef?.type?.let { classDefByOrNull(it) }
                    if (typeRef != null &&
                        initRef?.definingClass == typeRef.type &&
                        initRef.name == "<init>" &&
                        initRef.parameterTypes.isEmpty() &&
                        exClass?.superclass == "Ljava/lang/RuntimeException;"
                    ) {
                        mutableMethod.replaceInstruction(idx, "nop")
                        mutableMethod.replaceInstruction(idx + 1, "nop")
                        mutableMethod.replaceInstruction(idx + 2, "nop")
                        Logger.getLogger("DCIMAndBackupControl").info(
                            "Guarded CreateItemButtonText (${buttonTextMethod.definingClass}->${buttonTextMethod.name}, ex=${typeRef.type})",
                        )
                        break
                    }
                }
            }
        }

        // 9. Made For You (MFY) Feature Flags & Carousel Enablement
        // The MFY carousel, background sync, and creation settings in Google Photos are gated behind Phenotype flags:
        // - enable_made_for_you_carousel (controls MFY section in Create tab & MFYSectionDelegate loading)
        // - enable_made_for_you (controls Creations settings & remix creation sync)
        // - enable_remix_creations_in_mfy_carousel
        // - enable_made_for_you_assistant_card_backfill
        // - enable_auto_play_video_in_made_for_you_carousel_tiles
        // Because custom package names do not receive server-side Phenotype flag sync from Play Services,
        // we resolve the Photos Features class dynamically via MfySectionDelegate and force these getters to return true.
        if (delegateClassDef != null) {
            val lMethod = delegateClassDef.methods.find {
                it.parameterTypes.size == 1 && it.parameterTypes[0] == "Z" && it.returnType == "V"
            }
            if (lMethod != null) {
                val mfyMethodRef = lMethod.implementation?.instructions
                    ?.filterIsInstance<ReferenceInstruction>()
                    ?.mapNotNull { it.reference as? MethodReference }
                    ?.find { it.parameterTypes.isEmpty() && it.returnType == "Z" }

                if (mfyMethodRef != null) {
                    val featuresClassDef = mutableClassDefBy(mfyMethodRef.definingClass)
                    val mfyMethodNames = setOf(mfyMethodRef.name)
                    featuresClassDef.methods
                        .filter { m -> m.name in mfyMethodNames && m.parameterTypes.isEmpty() && m.returnType == "Z" }
                        .forEach { m ->
                            val mutableMethod = featuresClassDef.findMutableMethodOf(m)
                            val instrCount = mutableMethod.implementation?.instructions?.toList()?.size ?: 0
                            for (i in (instrCount - 1) downTo 0) {
                                mutableMethod.removeInstruction(i)
                            }
                            mutableMethod.addInstructions(
                                0,
                                """
                                const/4 v0, 0x1
                                return v0
                                """.trimIndent(),
                            )
                        }
                }
            }
        }

        // 10. Timeline Folder & Camera Roll Filtering (#46, #89)
        // Intercept compiled timeline SQL queries (tiles, date headers, counts) right before return.
        val timelineQueryMethod = TimelineQueryBuilderFingerprint.methodOrNull
        if (timelineQueryMethod != null) {
            val queryClassDef = mutableClassDefBy(timelineQueryMethod.definingClass)
            val mutableQueryMethod = queryClassDef.findMutableMethodOf(timelineQueryMethod)
            val liveInstructions = mutableQueryMethod.implementation?.instructions?.toList() ?: emptyList()
            val returnIdx = liveInstructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
            if (returnIdx != -1) {
                val returnReg = (liveInstructions[returnIdx] as OneRegisterInstruction).registerA
                mutableQueryMethod.addInstructions(
                    returnIdx,
                    """
                    invoke-static { v$returnReg }, Lapp/morphe/extension/shared/patches/PhotosTimelineFilter;->filterTimelineSqlQuery(Ljava/lang/String;)Ljava/lang/String;
                    move-result-object v$returnReg
                    """.trimIndent()
                )
            }
        }

        if (!patchedSaveMixin) {
            throw PatchException("Could not find SaveCreationMixin or its save execution method.")
        }
        if (!patchedMfyMixin) {
            throw PatchException("Could not find MFYCreationMixin or its save method.")
        }
    }
}
