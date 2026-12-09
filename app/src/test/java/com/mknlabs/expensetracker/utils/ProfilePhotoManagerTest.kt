package com.mknlabs.expensetracker.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePhotoManagerTest {

    @Test
    fun `resolvePhotoExtension returns gif for image gif mime type`() {
        assertEquals(
            "gif",
            ProfilePhotoManager.resolvePhotoExtension(
                mimeType = "image/gif",
                sourceUriString = "content://media/picker/0/123"
            )
        )
    }

    @Test
    fun `resolvePhotoExtension strips mime parameters and preserves webp`() {
        assertEquals(
            "webp",
            ProfilePhotoManager.resolvePhotoExtension(
                mimeType = "image/webp; charset=utf-8",
                sourceUriString = "https://example.com/avatar"
            )
        )
    }

    @Test
    fun `resolvePhotoExtension falls back to uri extension when mime is null`() {
        assertEquals(
            "gif",
            ProfilePhotoManager.resolvePhotoExtension(
                mimeType = null,
                sourceUriString = "https://cdn.example.com/avatar.GIF?size=256"
            )
        )
    }

    @Test
    fun `resolvePhotoExtension defaults to jpg when unknown`() {
        assertEquals(
            "jpg",
            ProfilePhotoManager.resolvePhotoExtension(
                mimeType = null,
                sourceUriString = "content://media/picker/0/456"
            )
        )
    }
}
