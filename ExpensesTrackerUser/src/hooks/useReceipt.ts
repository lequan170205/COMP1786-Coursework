import { useState, useCallback } from 'react'
import * as ImagePicker from 'expo-image-picker'
import { readAsStringAsync } from 'expo-file-system/legacy'
import { decode as atob } from 'base64-arraybuffer'
import { supabase } from '../lib/supabase'

type PickSource = 'camera' | 'gallery'

interface PendingReceipt {
  localUri: string
  mimeType: string
}

export interface UseReceiptResult {
  localReceiptUri: string | null
  loading: boolean
  uploadError: string | null
  pickFromCamera: () => Promise<void>
  pickFromGallery: () => Promise<void>
  clearReceipt: () => void
  uploadSelectedReceipt: (expenseId: string) => Promise<string | null>
  deleteStoredReceipt: (path: string | null) => Promise<void>
}

export interface UseReceiptOptions {
  onPick?: (localUri: string) => void
  onClear?: () => void
}

function getReceiptExtension(mimeType: string): string {
  switch (mimeType) {
    case 'image/png':
      return 'png'
    case 'image/webp':
      return 'webp'
    default:
      return 'jpg'
  }
}

export function normalizeReceiptPath(path: string | null | undefined): string | null {
  if (!path) return null

  const withoutQuery = path.split('?')[0]
  const publicPrefix = '/storage/v1/object/public/receipts/'
  const authenticatedPrefix = '/storage/v1/object/authenticated/receipts/'
  const signedPrefix = '/storage/v1/object/sign/receipts/'

  if (withoutQuery.includes(publicPrefix)) {
    return withoutQuery.split(publicPrefix)[1] ?? null
  }
  if (withoutQuery.includes(authenticatedPrefix)) {
    return withoutQuery.split(authenticatedPrefix)[1] ?? null
  }
  if (withoutQuery.includes(signedPrefix)) {
    return withoutQuery.split(signedPrefix)[1] ?? null
  }
  if (withoutQuery.startsWith('receipts/')) {
    return withoutQuery.slice('receipts/'.length)
  }

  return withoutQuery
}

async function uploadReceiptFromUri(
  fileUri: string,
  mimeType: string,
  expenseId: string
): Promise<string | null> {
  const ext = getReceiptExtension(mimeType)
  const filePath = `${expenseId}/receipt.${ext}`

  const base64String = await readAsStringAsync(fileUri, {
    encoding: 'base64',
  })
  const bytes = atob(base64String)

  const { data, error } = await supabase.storage
    .from('receipts')
    .upload(filePath, bytes, {
      contentType: mimeType,
      cacheControl: '3600',
      upsert: true,
    })

  if (error) {
    console.warn('[useReceipt] upload failed:', {
      message: error.message,
      status: (error as { status?: number }).status,
      name: error.name,
    })
    return null
  }

  return data.path
}

async function pickReceipt(source: PickSource): Promise<PendingReceipt | null> {
  if (source === 'camera') {
    const cameraStatus = await ImagePicker.requestCameraPermissionsAsync()
    if (cameraStatus.status !== 'granted') {
      throw new Error('Camera permission denied. Enable it in Settings.')
    }
  } else {
    const libraryStatus = await ImagePicker.requestMediaLibraryPermissionsAsync()
    if (libraryStatus.status !== 'granted') {
      throw new Error('Photo library permission denied. Enable it in Settings.')
    }
  }

  const result =
    source === 'camera'
      ? await ImagePicker.launchCameraAsync({
          mediaTypes: ['images'],
          allowsEditing: true,
          quality: 0.7,
          base64: false,
        })
      : await ImagePicker.launchImageLibraryAsync({
          mediaTypes: ['images'],
          allowsEditing: true,
          quality: 0.7,
          base64: false,
        })

  if (result.canceled || !result.assets?.[0]) {
    return null
  }

  const asset = result.assets[0]
  return {
    localUri: asset.uri,
    mimeType: asset.mimeType ?? 'image/jpeg',
  }
}

export async function getSignedReceiptUrl(
  path: string,
  expiresInSeconds = 3600
): Promise<string | null> {
  const normalizedPath = normalizeReceiptPath(path)
  if (!normalizedPath) return null

  const { data, error } = await supabase.storage
    .from('receipts')
    .createSignedUrl(normalizedPath, expiresInSeconds)

  if (error) {
    console.warn('[useReceipt] signed URL failed:', error.message)
    return null
  }

  return data.signedUrl
}

export function useReceipt(options?: UseReceiptOptions): UseReceiptResult {
  const [pendingReceipt, setPendingReceipt] = useState<PendingReceipt | null>(null)
  const [loading, setLoading] = useState(false)
  const [uploadError, setUploadError] = useState<string | null>(null)
  const onPick = options?.onPick
  const onClear = options?.onClear

  const clearReceipt = useCallback(() => {
    setPendingReceipt(null)
    setUploadError(null)
    setLoading(false)
    onClear?.()
  }, [onClear])

  const handlePick = useCallback(
    async (source: PickSource) => {
      setLoading(true)
      setUploadError(null)

      try {
        const receipt = await pickReceipt(source)
        if (receipt) {
          setPendingReceipt(receipt)
          onPick?.(receipt.localUri)
        }
      } catch (error) {
        const message = error instanceof Error ? error.message : 'Could not access photos.'
        setUploadError(message)
      } finally {
        setLoading(false)
      }
    },
    [onPick]
  )

  const uploadSelectedReceipt = useCallback(
    async (expenseId: string) => {
      if (!pendingReceipt) return null

      setLoading(true)
      setUploadError(null)

      try {
        const storagePath = await uploadReceiptFromUri(
          pendingReceipt.localUri,
          pendingReceipt.mimeType,
          expenseId
        )

        if (!storagePath) {
          setUploadError('Upload failed. The receipt was not attached.')
          return null
        }

        return storagePath
      } catch (error) {
        const message = error instanceof Error ? error.message : 'Upload failed.'
        setUploadError(message)
        return null
      } finally {
        setLoading(false)
      }
    },
    [pendingReceipt]
  )

  const deleteStoredReceipt = useCallback(async (path: string | null) => {
    const normalizedPath = normalizeReceiptPath(path)
    if (!normalizedPath) return

    const { error } = await supabase.storage
      .from('receipts')
      .remove([normalizedPath])

    if (error) {
      console.warn('[useReceipt] delete failed:', error.message)
    }
  }, [])

  return {
    localReceiptUri: pendingReceipt?.localUri ?? null,
    loading,
    uploadError,
    pickFromCamera: () => handlePick('camera'),
    pickFromGallery: () => handlePick('gallery'),
    clearReceipt,
    uploadSelectedReceipt,
    deleteStoredReceipt,
  }
}
