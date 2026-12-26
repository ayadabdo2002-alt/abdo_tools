package com.example.data

import com.example.model.Product
import com.example.model.ProductConstraints
import com.example.model.ProductInput
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProductRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun productsCollection(userId: String) =
        db.collection("users").document(userId).collection("products")

    private fun seedMetaDocument(userId: String) =
        db.collection("users").document(userId).collection("meta").document("catalog_state")

    private fun requireAuthorizedUser(expectedUserId: String): String {
        val currentUid = auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google قبل تنفيذ العملية.")
        check(currentUid == expectedUserId) {
            "تغير الحساب المسجل. يرجى المحاولة مرة أخرى."
        }
        return currentUid
    }

    fun observeProducts(userId: String): Flow<List<Product>> {
        val path = "users/$userId/products"
        return productsCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Product::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun ensureInitialSamples(userId: String): Result<Unit> {
        val metaPath = "users/$userId/meta/catalog_state"
        return try {
            val uid = requireAuthorizedUser(userId)
            val metaRef = seedMetaDocument(uid)
            val metaSnapshot = metaRef.get().await()
            if (metaSnapshot.exists()) {
                return Result.success(Unit)
            }

            // Double-check if user already has products to avoid overwriting an existing catalog
            val existingProducts = productsCollection(uid).limit(1).get().await()
            val batch = db.batch()

            if (existingProducts.isEmpty) {
                SampleProducts.items.forEach { seed ->
                    val docRef = productsCollection(uid).document(seed.id)
                    batch.set(docRef, buildCreatePayload(uid, seed.input))
                }
            }

            batch.set(
                metaRef,
                mapOf(
                    "userId" to uid,
                    "seeded" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, metaPath)
            Result.failure(e)
        }
    }

    suspend fun addProduct(userId: String, input: ProductInput): Result<String> {
        var docPath = "users/$userId/products"
        return try {
            val uid = requireAuthorizedUser(userId)
            validateInput(input)
            val docRef = productsCollection(uid).document()
            docPath = docRef.path
            docRef.set(buildCreatePayload(uid, input)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProduct(
        userId: String,
        productId: String,
        input: ProductInput
    ): Result<Unit> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(productId.isNotBlank()) { "معرّف المنتج غير صالح." }
            validateInput(input)
            val docRef = productsCollection(uid).document(productId)
            docPath = docRef.path

            val updatePayload = mutableMapOf<String, Any>(
                "name" to input.name.trim(),
                "description" to input.description.trim(),
                "priceDzd" to input.priceDzd,
                "category" to input.category.code,
                "inStock" to input.inStock,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            updatePayload["imageUrl"] = input.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
                ?: FieldValue.delete()
            updatePayload["imageData"] = input.imageData?.trim()?.takeIf { it.isNotEmpty() }
                ?: FieldValue.delete()
            updatePayload["presetImageKey"] = input.presetImageKey?.trim()?.takeIf { it.isNotEmpty() }
                ?: FieldValue.delete()

            docRef.update(updatePayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleStock(
        userId: String,
        productId: String,
        inStock: Boolean
    ): Result<Unit> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(productId.isNotBlank()) { "معرّف المنتج غير صالح." }
            val docRef = productsCollection(uid).document(productId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "inStock" to inStock,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(userId: String, productId: String): Result<Unit> {
        var docPath = "users/$userId/products/$productId"
        return try {
            val uid = requireAuthorizedUser(userId)
            require(productId.isNotBlank()) { "معرّف المنتج غير صالح." }
            val docRef = productsCollection(uid).document(productId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun validateInput(input: ProductInput) {
        val trimmedName = input.name.trim()
        require(trimmedName.isNotEmpty() && trimmedName.length <= ProductConstraints.MAX_NAME_LENGTH) {
            "اسم المنتج غير صالح."
        }
        val trimmedDesc = input.description.trim()
        require(trimmedDesc.isNotEmpty() && trimmedDesc.length <= ProductConstraints.MAX_DESCRIPTION_LENGTH) {
            "وصف المنتج غير صالح."
        }
        require(input.priceDzd.isFinite() && input.priceDzd in 0.0..ProductConstraints.MAX_PRICE_DZD) {
            "السعر غير صالح."
        }
        input.imageUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { url ->
            require(
                url.length in 8..ProductConstraints.MAX_IMAGE_URL_LENGTH &&
                    (url.startsWith("https://") || url.startsWith("http://"))
            ) {
                "رابط الصورة غير صالح."
            }
        }
        input.imageData?.trim()?.takeIf { it.isNotEmpty() }?.let { dataUri ->
            require(
                dataUri.length in 25..ProductConstraints.MAX_IMAGE_DATA_LENGTH &&
                    dataUri.startsWith("data:image/")
            ) {
                "بيانات الصورة غير صالحة أو كبيرة جداً."
            }
        }
    }

    private fun buildCreatePayload(uid: String, input: ProductInput): Map<String, Any> {
        val payload = linkedMapOf<String, Any?>(
            "userId" to uid,
            "name" to input.name.trim(),
            "description" to input.description.trim(),
            "priceDzd" to input.priceDzd,
            "category" to input.category.code,
            "inStock" to input.inStock,
            "imageUrl" to input.imageUrl?.trim()?.takeIf { it.isNotEmpty() },
            "imageData" to input.imageData?.trim()?.takeIf { it.isNotEmpty() },
            "presetImageKey" to input.presetImageKey?.trim()?.takeIf { it.isNotEmpty() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return payload.filterValues { it != null } as Map<String, Any>
    }
}
