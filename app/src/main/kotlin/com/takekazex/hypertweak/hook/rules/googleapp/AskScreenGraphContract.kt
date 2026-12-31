package com.takekazex.hypertweak.hook.rules.googleapp

import com.takekazex.hypertweak.hook.base.dex.DexControlFlow
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex.Value
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec as Codec
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Recover the feature's connected ownership graph, without diagnostic text or obfuscated names. */
internal object AskScreenGraphContract {
    data class FieldUses(val readers: List<MethodReference>, val writers: List<MethodReference>)
    data class Match(
        val eligibility: String, val constructor: String?, val hint: String?, val cached: String,
        val modelCoordinator: String?, val entryOwner: String, val entry: String,
    ) {
        val hasHintModel: Boolean
            get() = constructor != null && hint != null && modelCoordinator != null
    }

    data class ModelFields(val attachment: String?, val suppressHint: String?)

    data class ModelIndicator(
        val peerConstructor: String,
        val flag: String,
        val createView: String,
    )

    data class ModelPersistence(
        val selectItemMethod: String,
        val modelsSectionEnum: String,
        val defaultModelMethod: String,
        val forNumberMethod: String,
        val configField: String,
        val capabilitiesField: String,
        val supportedModelsField: String,
    )

    fun resolve(
        index: DexOperandIndex,
        thumbnail: String,
        callers: (MethodReference) -> List<MethodReference>,
        uses: (FieldReference) -> FieldUses,
        isOmniEntry: (MethodReference) -> Boolean,
    ): List<Match> {
        val root = index.definition(thumbnail) ?: return emptyList()
        val coordinatorTypes = index.classDefinition(root.definingClass)?.instanceFields?.toList().orEmpty().map { it.type }.distinct()
        val matches = LinkedHashSet<Match>()
        coordinatorTypes.forEach { owner ->
            index.declared(owner).filter { it.accessFlags and 8 == 0 && it.parameterTypes.isEmpty() && it.returnType == "Z" }.forEach gate@ { gate ->
                val code = index.code(gate)
                val entry = code.calls.map { it.method }.distinctBy(Codec::descriptor).singleOrNull() ?: return@gate
                if (entry.parameterTypes.isNotEmpty() || entry.returnType != "Z" || !isOmniEntry(entry)) return@gate
                val fields = code.reads.distinctBy(Codec::descriptor)
                if (fields.size != 2 || fields.any { it.definingClass != owner }) return@gate
                val cached = fields.singleOrNull { it.type == "Z" } ?: return@gate
                val entryOwner = fields.singleOrNull { it.type == entry.definingClass } ?: return@gate
                val gateDescriptor = Codec.descriptor(gate)
                val gateCallers = callers(gate)
                var matchedLegacyModel = false
                gateCallers.filter { it.parameterTypes.isEmpty() && it.returnType == "V" }.forEach reader@ { reader ->
                    val readerFields = index.code(reader).reads.distinctBy(Codec::descriptor)
                        .filter { it.definingClass == reader.definingClass }
                    val coordinator = readerFields.singleOrNull { it.type == owner } ?: return@reader
                    readerFields.filter { it.type == "Z" }.forEach hint@ { hint ->
                        val accesses = uses(hint)
                        val constructor = accesses.writers.filter { it.name == "<init>" && it.definingClass == reader.definingClass }
                            .distinctBy(Codec::descriptor).singleOrNull() ?: return@hint
                        if (accesses.readers.none { rendersHint(index, it, reader.definingClass) }) return@hint
                        matchedLegacyModel = true
                        matches += Match(gateDescriptor, Codec.descriptor(constructor), Codec.descriptor(hint),
                            Codec.descriptor(cached), Codec.descriptor(coordinator), Codec.descriptor(entryOwner), Codec.descriptor(entry))
                    }
                }
                if (!matchedLegacyModel && gateCallers.any { directlyControlsHint(index, it, gateDescriptor) }) {
                    matches += Match(gateDescriptor, null, null,
                        Codec.descriptor(cached), null, Codec.descriptor(entryOwner), Codec.descriptor(entry))
                }
            }
        }
        return matches.toList()
    }

    /** Native fragment tag lookup; no FragmentManager field names or getFragments API assumption. */
    fun fragmentLookup(index: DexOperandIndex, manager: String, fragment: String): String? =
        index.declared(manager).filter { it.accessFlags and 8 != 0 &&
            it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;") && it.returnType == fragment
        }.filter { method ->
            val call = index.code(method).calls.singleOrNull()?.method
            call?.definingClass == "Landroid/view/View;" && call.name == "getTag" &&
                call.parameterTypes.map(CharSequence::toString) == listOf("I")
        }.singleOrNull()?.let(Codec::descriptor)

    private fun rendersHint(index: DexOperandIndex, reader: MethodReference, model: String): Boolean {
        val calls = renderingMethods(index, reader, model).flatMap { index.code(it).calls }
        return calls.any { isSetHint(it.method) } && calls.any {
            it.method.definingClass == model && it.method.parameterTypes.isEmpty() &&
                (it.method.returnType.startsWith("L") || it.method.returnType.startsWith("["))
        }
    }

    fun modelFields(index: DexOperandIndex, graph: Match, hintReaders: List<MethodReference>): ModelFields? {
        val constructorDescriptor = graph.constructor ?: return null
        val hintDescriptor = graph.hint ?: return null
        val constructor = index.definition(constructorDescriptor) ?: return null
        val model = constructor.definingClass
        val attachmentDecisions = hintReaders.flatMap { reader ->
            val code = index.code(reader)
            code.branches.mapNotNull { branch ->
                val decision = branch.value as? Value.Call ?: return@mapNotNull null
                if (!branch.skipsWhenFalse || !DexOperandIndex.isInstanceGetter(decision.method, model, "Z")) {
                    return@mapNotNull null
                }
                decision.method.takeIf {
                    code.calls.any { call ->
                        call.method.definingClass == "Landroid/widget/ImageView;" &&
                            call.method.name == "setImageBitmap" && branch.controls(code, call.address, onTrue = true)
                    }
                }
            }
        }.distinctBy(Codec::descriptor)
        val attachment = when (attachmentDecisions.size) {
            0 -> null
            1 -> attachmentField(index, graph, attachmentDecisions.single()) ?: return null
            else -> return null
        }

        val suppression = hintReaders.flatMap { renderingMethods(index, it, model) }
            .distinctBy(Codec::descriptor).flatMap { method ->
                val code = index.code(method)
                val hintCalls = code.calls.filter { isSetHint(it.method) }
                code.branches.mapNotNull { branch ->
                    val field = (branch.value as? Value.Field)?.field ?: return@mapNotNull null
                    if (field.definingClass != model || field.type != "Z" || method.definingClass != model) {
                        return@mapNotNull null
                    }
                    val blank = hintCalls.singleOrNull {
                        it.arguments.getOrNull(1) == Value.Text("") && branch.controls(code, it.address, onTrue = true)
                    } ?: return@mapNotNull null
                    field.takeIf {
                        hintCalls.any { call ->
                            val source = call.arguments.getOrNull(1) as? Value.Call
                            source?.method?.let { it.name == "getString" && it.returnType == "Ljava/lang/String;" } == true &&
                                source.arguments.getOrNull(1) == Value.Argument(0) &&
                                blank.arguments.firstOrNull() == call.arguments.firstOrNull() &&
                                branch.controls(code, call.address, onTrue = false)
                        }
                    }
                }
            }.distinctBy(Codec::descriptor)
        if (suppression.size > 1) return null

        val attachmentDescriptor = attachment?.let(Codec::descriptor)
        val suppressionDescriptor = suppression.singleOrNull()?.let(Codec::descriptor)
        val fields = listOfNotNull(hintDescriptor, attachmentDescriptor, suppressionDescriptor)
        val arguments = fields.map { field ->
            val write = index.code(constructor).writes.singleOrNull { Codec.descriptor(it.first) == field }
            (write?.second as? Value.Argument)?.index ?: return null
        }.toSet()
        if (AskScreenModelContract.fields(index, constructorDescriptor, arguments)?.toSet() != fields.toSet()) return null
        return ModelFields(attachmentDescriptor, suppressionDescriptor)
    }

    private fun attachmentField(index: DexOperandIndex, graph: Match, decision: MethodReference): FieldReference? {
        val code = index.code(decision)
        val eligibility = code.branches.singleOrNull { branch ->
            val call = branch.value as? Value.Call
            branch.skipsWhenFalse && call != null && Codec.descriptor(call.method) == graph.eligibility &&
                (call.arguments.singleOrNull() as? Value.Field)?.field?.let(Codec::descriptor) == graph.modelCoordinator
        } ?: return null
        return code.branches.mapNotNull { branch ->
            val field = (branch.value as? Value.Field)?.field ?: return@mapNotNull null
            field.takeIf { branch.skipsWhenFalse && branch.end == eligibility.end &&
                branch.controls(code, eligibility.start, onTrue = true) &&
                it.definingClass == decision.definingClass && it.type == "Z" }
        }.singleOrNull()
    }

    /**
     * Resolves a host protobuf/product enum constant by its declared enum name from `<clinit>`.
     * Like `OMNI`, these are product enum constants rather than obfuscated symbols.
     */
    fun enumConstantField(index: DexOperandIndex, clinits: List<MethodReference>, enumName: String): FieldReference? {
        val matches = clinits.filter { it.name == "<clinit>" }.distinctBy(Codec::descriptor).mapNotNull { clinit ->
            val enumType = clinit.definingClass
            val code = index.code(clinit)
            val allocations = code.calls.mapNotNull { call ->
                if (call.method.definingClass != enumType || call.method.name != "<init>") return@mapNotNull null
                if (call.arguments.getOrNull(1) != Value.Text(enumName)) return@mapNotNull null
                call.arguments.firstOrNull() as? Value.Allocation
            }.distinct()
            val allocation = allocations.singleOrNull() ?: return@mapNotNull null
            code.writes.mapNotNull { (field, value) ->
                field.takeIf { it.definingClass == enumType && it.type == enumType && value == allocation }
            }.distinctBy(Codec::descriptor).singleOrNull()
        }.distinctBy(Codec::descriptor)
        return matches.singleOrNull()
    }

    /**
     * Resolves the text-input peer boolean (`Lfylx.B`) that enables the selected-model label
     * (e.g. `4 Carbon`) next to the `+` button.
     */
    fun resolveModelIndicator(
        index: DexOperandIndex,
        modelUnspecified: FieldReference,
        modelRegular: FieldReference,
        regularReaders: List<MethodReference>,
    ): ModelIndicator? {
        val modelEnumType = modelRegular.definingClass
        if (modelUnspecified.definingClass != modelEnumType) return null
        val unspecifiedDescriptor = Codec.descriptor(modelUnspecified)
        val regularDescriptor = Codec.descriptor(modelRegular)

        val predicate = regularReaders.filter { method ->
            isStatic(index, method) == true &&
                method.returnType == "Z" &&
                method.parameterTypes.map(CharSequence::toString) == listOf(modelEnumType, "Z") &&
                index.code(method).reads.map(Codec::descriptor).let { reads ->
                    unspecifiedDescriptor in reads && regularDescriptor in reads
                }
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null

        val peerType = predicate.definingClass
        val peerCtor = uniqueConstructor(index, peerType) ?: return null
        val peerCtorDescriptor = Codec.descriptor(peerCtor)
        val predicateDescriptor = Codec.descriptor(predicate)

        val helper = index.declared(peerType).filter { method ->
            method.accessFlags and 8 != 0 &&
                method.returnType == "Z" &&
                method.parameterTypes.map(CharSequence::toString) == listOf(peerType, modelEnumType) &&
                index.code(method).calls.any { Codec.descriptor(it.method) == predicateDescriptor }
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null
        val helperDescriptor = Codec.descriptor(helper)

        val createView = index.declared(peerType).filter { method ->
            method.accessFlags and 8 == 0 &&
                method.returnType == "Landroid/view/View;" &&
                method.parameterTypes.map(CharSequence::toString) ==
                listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;")
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null

        val code = index.code(createView)
        val helperCalls = code.calls.filter { Codec.descriptor(it.method) == helperDescriptor }
        if (helperCalls.isEmpty()) return null

        val flag = code.branches.mapNotNull { branch ->
            if (!branch.skipsWhenFalse) return@mapNotNull null
            val field = (branch.value as? Value.Field)?.field ?: return@mapNotNull null
            if (field.definingClass != peerType || field.type != "Z") return@mapNotNull null
            if (helperCalls.none { branch.controls(code, it.address, onTrue = true) }) return@mapNotNull null
            val descriptor = Codec.descriptor(field)
            descriptor.takeIf { isDirectConstructorBoolean(index, peerCtorDescriptor, it) }
        }.distinct().singleOrNull() ?: return null

        return ModelIndicator(
            peerConstructor = peerCtorDescriptor,
            flag = flag,
            createView = Codec.descriptor(createView),
        )
    }

    /**
     * Resolves the plus-menu item selector (`Lfzmw.i`) and default-model selector (`Lfyjp.a`) so
     * the user's chosen model can be remembered and restored across Ask Screen sessions while
     * checking the server's supported-model list from the searchbox config proto.
     */
    fun resolveModelPersistence(
        index: DexOperandIndex,
        modelRegular: FieldReference,
        regularReaders: List<MethodReference>,
        callers: (MethodReference) -> List<MethodReference>,
    ): ModelPersistence? {
        val modelEnumType = modelRegular.definingClass
        val forNumber = index.declared(modelEnumType).filter { method ->
            method.accessFlags and 8 != 0 &&
                method.returnType == modelEnumType &&
                method.parameterTypes.map(CharSequence::toString) == listOf("I")
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null

        val fallback = regularReaders.filter { method ->
            isStatic(index, method) == true &&
                method.returnType == modelEnumType &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString().startsWith("L")
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null

        val configType = fallback.parameterTypes[0].toString()
        val fallbackReads = index.code(fallback).reads.distinctBy(Codec::descriptor)
        fun uniqueInstanceRead(ownerType: String): FieldReference? {
            val instanceFields = index.classDefinition(ownerType)?.instanceFields
                ?.map(Codec::descriptor)?.toSet().orEmpty()
            return fallbackReads.filter {
                it.definingClass == ownerType && Codec.descriptor(it) in instanceFields && it.type.startsWith("L")
            }.singleOrNull()
        }
        val configField = uniqueInstanceRead(configType) ?: return null
        val capabilitiesField = uniqueInstanceRead(configField.type) ?: return null
        val supportedModelsField = uniqueInstanceRead(capabilitiesField.type) ?: return null

        // Instance method up to 17.84, static from 17.86: R8 decides that, not the contract.
        val defaultModelMethod = callers(fallback).filter { caller ->
            caller.returnType == modelEnumType &&
                caller.parameterTypes.map(CharSequence::toString) == listOf(configType, "Z", "Z", "Z", "Z")
        }.distinctBy(Codec::descriptor).singleOrNull() ?: return null

        val selectMatches = callers(forNumber).mapNotNull { caller ->
            if (isStatic(index, caller) != false || caller.returnType != "V") return@mapNotNull null
            val params = caller.parameterTypes.map(CharSequence::toString)
            if (params.size != 2 || params[1] != "Ljava/lang/String;" || !params[0].startsWith("L")) {
                return@mapNotNull null
            }
            val sectionType = params[0]
            val sectionClinit = index.declared(sectionType).singleOrNull { it.name == "<clinit>" }
                ?: return@mapNotNull null
            val modelsSection = enumConstantField(index, listOf(sectionClinit), "MODELS")
                ?: return@mapNotNull null
            caller to modelsSection
        }.distinctBy { Codec.descriptor(it.first) }
        val (selectItemMethod, modelsSectionEnum) = selectMatches.singleOrNull() ?: return null

        return ModelPersistence(
            selectItemMethod = Codec.descriptor(selectItemMethod),
            modelsSectionEnum = Codec.descriptor(modelsSectionEnum),
            defaultModelMethod = Codec.descriptor(defaultModelMethod),
            forNumberMethod = Codec.descriptor(forNumber),
            configField = Codec.descriptor(configField),
            capabilitiesField = Codec.descriptor(capabilitiesField),
            supportedModelsField = Codec.descriptor(supportedModelsField),
        )
    }

    private fun isStatic(index: DexOperandIndex, method: MethodReference): Boolean? =
        index.definition(method)?.let { it.accessFlags and 8 != 0 }

    private fun uniqueConstructor(index: DexOperandIndex, owner: String): MethodReference? =
        index.declared(owner).filter { it.name == "<init>" }.distinctBy(Codec::descriptor).singleOrNull()

    private fun isDirectConstructorBoolean(index: DexOperandIndex, constructor: String, field: String): Boolean {
        val write = index.code(constructor).writes.singleOrNull { Codec.descriptor(it.first) == field } ?: return false
        val argIndex = (write.second as? Value.Argument)?.index ?: return false
        return AskScreenModelContract.fields(index, constructor, setOf(argIndex)) == listOf(field)
    }

    private fun DexOperandIndex.Branch.controls(code: DexOperandIndex.Code, target: Int, onTrue: Boolean): Boolean {
        val edge = code.edges[start]?.getOrNull(if (skipsWhenFalse == onTrue) 0 else 1) ?: return false
        return DexControlFlow.edgeDominates(code.edges, code.roots, start, edge, target)
    }

    private fun isSetHint(method: MethodReference): Boolean =
        method.definingClass == "Landroid/widget/TextView;" && method.name == "setHint" &&
            method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/CharSequence;")

    private fun directlyControlsHint(index: DexOperandIndex, caller: MethodReference, gateDescriptor: String): Boolean {
        val code = index.code(caller)
        val hintCalls = code.calls.filter { isSetHint(it.method) }
        if (hintCalls.isEmpty()) return false
        return code.branches.any { branch ->
            val call = branch.value as? Value.Call ?: return@any false
            branch.skipsWhenFalse && Codec.descriptor(call.method) == gateDescriptor &&
                hintCalls.any { hintCall -> branch.controls(code, hintCall.address, onTrue = true) }
        }
    }

    private fun renderingMethods(index: DexOperandIndex, reader: MethodReference, model: String): List<MethodReference> {
        val allowedOwners = setOf(model, reader.definingClass)
        val pending = java.util.ArrayDeque<MethodReference>().apply { add(reader) }
        val visited = HashSet<String>()
        val methods = ArrayList<MethodReference>()
        while (pending.isNotEmpty()) {
            val method = pending.removeFirst()
            if (!visited.add(Codec.descriptor(method))) continue
            methods.add(method)
            index.code(method).calls.map { it.method }.filter { it.definingClass in allowedOwners }.forEach(pending::add)
        }
        return methods
    }
}
