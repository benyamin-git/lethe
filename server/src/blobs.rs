use sha2::{Digest, Sha256};
use std::io;
use std::path::{Path, PathBuf};
use tokio::fs::{self, File, OpenOptions};
use tokio::io::{AsyncReadExt, AsyncSeekExt, AsyncWriteExt, SeekFrom};
use tokio::sync::{Mutex, MutexGuard};
use uuid::Uuid;

/// Content-addressed blob files plus the temporary directory used while an
/// upload is in progress. Published files are named by their SHA-256 hex
/// digest, so a stored file's name is also its integrity check.
#[derive(Debug)]
pub struct BlobStore {
    root: PathBuf,
    uploads: PathBuf,
    write_lock: Mutex<()>,
}

/// A SHA-256 digest as lowercase hex, the only hash form accepted in paths.
pub fn is_sha256(value: &str) -> bool {
    value.len() == 64
        && value
            .bytes()
            .all(|byte| matches!(byte, b'0'..=b'9' | b'a'..=b'f'))
}

impl BlobStore {
    pub fn new(root: PathBuf, uploads: PathBuf) -> Self {
        Self {
            root,
            uploads,
            write_lock: Mutex::new(()),
        }
    }

    pub fn from_data_dir(data_dir: &Path) -> Self {
        Self::new(data_dir.join("blobs"), data_dir.join("uploads"))
    }

    pub fn root(&self) -> &Path {
        &self.root
    }

    pub fn uploads_dir(&self) -> &Path {
        &self.uploads
    }

    pub async fn ensure_dirs(&self) -> io::Result<()> {
        fs::create_dir_all(&self.root).await?;
        fs::create_dir_all(&self.uploads).await
    }

    /// Serializes upload writes so two chunks can never append concurrently.
    pub async fn lock_writes(&self) -> MutexGuard<'_, ()> {
        self.write_lock.lock().await
    }

    /// The final path for a hash. Blobs are sharded by the first four hex
    /// characters: `blobs/<first2>/<next2>/<sha256>`.
    pub fn path_for(&self, hash: &str) -> PathBuf {
        if !is_sha256(hash) {
            return self.root.join("_invalid");
        }
        self.root.join(&hash[..2]).join(&hash[2..4]).join(hash)
    }

    /// The temporary path for an upload session.
    pub fn upload_path(&self, id: Uuid) -> PathBuf {
        self.uploads.join(format!("{id}.part"))
    }

    pub fn exists(&self, hash: &str) -> bool {
        is_sha256(hash) && self.path_for(hash).is_file()
    }

    pub async fn size(&self, hash: &str) -> io::Result<Option<u64>> {
        let path = self.path_for(hash);
        match fs::metadata(path).await {
            Ok(metadata) => Ok(Some(metadata.len())),
            Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(None),
            Err(error) => Err(error),
        }
    }

    /// Opens a published blob and seeks to `start`.
    pub async fn open_range(&self, hash: &str, start: u64) -> io::Result<File> {
        let mut file = File::open(self.path_for(hash)).await?;
        file.seek(SeekFrom::Start(start)).await?;
        Ok(file)
    }

    /// Atomically publishes a verified temporary file. If another writer won
    /// the same content-addressed race, the temporary copy is discarded.
    pub async fn publish(&self, temp: &Path, hash: &str) -> io::Result<u64> {
        let size = fs::metadata(temp).await?.len();
        let destination = self.path_for(hash);

        if destination.is_file() {
            fs::remove_file(temp).await?;
        } else {
            if let Some(parent) = destination.parent() {
                fs::create_dir_all(parent).await?;
            }
            fs::rename(temp, destination).await?;
        }

        Ok(size)
    }

    pub async fn delete(&self, hash: &str) -> io::Result<()> {
        match fs::remove_file(self.path_for(hash)).await {
            Ok(()) => Ok(()),
            Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(()),
            Err(error) => Err(error),
        }
    }
}

/// Streams a file through SHA-256 and returns the lowercase digest plus size.
pub async fn hash_file(path: &Path) -> io::Result<(String, u64)> {
    let mut file = File::open(path).await?;
    let mut hasher = Sha256::new();
    let mut buffer = vec![0u8; 64 * 1024];
    let mut size = 0u64;

    loop {
        let read = file.read(&mut buffer).await?;
        if read == 0 {
            break;
        }
        hasher.update(&buffer[..read]);
        size += read as u64;
    }

    Ok((hex_digest(hasher.finalize()), size))
}

/// Appends a chunk to an upload's temporary file and flushes it to the OS.
pub async fn append_chunk(path: &Path, chunk: &[u8]) -> io::Result<()> {
    let mut file = OpenOptions::new()
        .create(true)
        .append(true)
        .open(path)
        .await?;
    file.write_all(chunk).await?;
    file.flush().await
}

fn hex_digest(digest: impl AsRef<[u8]>) -> String {
    let bytes = digest.as_ref();
    let mut hex = String::with_capacity(bytes.len() * 2);
    for byte in bytes {
        use std::fmt::Write;
        write!(&mut hex, "{byte:02x}").expect("writing to a String cannot fail");
    }
    hex
}

/// Every regular file under the blob root, in unspecified order.
pub fn blob_files(root: &Path) -> io::Result<Vec<PathBuf>> {
    let mut files = Vec::new();
    if !root.exists() {
        return Ok(files);
    }

    let mut stack = vec![root.to_path_buf()];
    while let Some(directory) = stack.pop() {
        for entry in std::fs::read_dir(&directory)? {
            let entry = entry?;
            let file_type = entry.file_type()?;
            if file_type.is_dir() {
                stack.push(entry.path());
            } else if file_type.is_file() {
                files.push(entry.path());
            }
        }
    }
    Ok(files)
}
