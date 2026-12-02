/** Artist ka shape. */
export interface Artist {
  id: string;
  name: string;
  about: string;
  dob?: string;
  coverImageKey: string;
  status?: string;
}

/** CreateArtistFormData ka shape. */
export interface CreateArtistFormData {
  name: string;
  about: string;
  dob: string;
  coverImage: File | null;
}

/** ArtistUploadStats ka shape. */
export interface ArtistUploadStats {
  loadedText?: string;
  speedText?: string;
}

/** UploadErrorState ka shape. */
export interface UploadErrorState {
  title?: string;
  message: string;
  isNetworkError?: boolean;
  canRetry?: boolean;
}
