#include <jni.h>

#include <taglib/fileref.h>
#include <taglib/audioproperties.h>
#include <taglib/toolkit/tpropertymap.h>
#include <taglib/toolkit/tvariant.h>

#include <cstdint>
#include <string>
#include <vector>

namespace {

constexpr const char *kNativeTagsClass = "dev/benyamin/lethe/data/tags/NativeTags";
constexpr const char *kNativeTagsSignature =
    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;"
    "Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;"
    "Ljava/lang/String;Ljava/lang/String;[BJIII)V";

std::string toUtf8(JNIEnv *env, jstring value) {
    if (value == nullptr) {
        return {};
    }

    const jsize length = env->GetStringLength(value);
    const jchar *chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) {
        return {};
    }

    std::string utf8;
    utf8.reserve(static_cast<size_t>(length));

    for (jsize i = 0; i < length; ++i) {
        char32_t codePoint = chars[i];
        if (codePoint >= 0xD800 && codePoint <= 0xDBFF && i + 1 < length) {
            const char32_t low = chars[i + 1];
            if (low >= 0xDC00 && low <= 0xDFFF) {
                codePoint = 0x10000 + ((codePoint - 0xD800) << 10) + (low - 0xDC00);
                ++i;
            }
        }

        if (codePoint <= 0x7F) {
            utf8.push_back(static_cast<char>(codePoint));
        } else if (codePoint <= 0x7FF) {
            utf8.push_back(static_cast<char>(0xC0 | (codePoint >> 6)));
            utf8.push_back(static_cast<char>(0x80 | (codePoint & 0x3F)));
        } else if (codePoint <= 0xFFFF) {
            utf8.push_back(static_cast<char>(0xE0 | (codePoint >> 12)));
            utf8.push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3F)));
            utf8.push_back(static_cast<char>(0x80 | (codePoint & 0x3F)));
        } else {
            utf8.push_back(static_cast<char>(0xF0 | (codePoint >> 18)));
            utf8.push_back(static_cast<char>(0x80 | ((codePoint >> 12) & 0x3F)));
            utf8.push_back(static_cast<char>(0x80 | ((codePoint >> 6) & 0x3F)));
            utf8.push_back(static_cast<char>(0x80 | (codePoint & 0x3F)));
        }
    }

    env->ReleaseStringChars(value, chars);
    return utf8;
}

jstring toJString(JNIEnv *env, const std::string &utf8) {
    if (utf8.empty()) {
        return nullptr;
    }

    std::u16string utf16;
    utf16.reserve(utf8.size());

    for (size_t i = 0; i < utf8.size();) {
        const auto byte = static_cast<unsigned char>(utf8[i]);
        char32_t codePoint = 0;
        size_t length = 0;

        if (byte < 0x80) {
            codePoint = byte;
            length = 1;
        } else if ((byte & 0xE0) == 0xC0) {
            codePoint = byte & 0x1F;
            length = 2;
        } else if ((byte & 0xF0) == 0xE0) {
            codePoint = byte & 0x0F;
            length = 3;
        } else if ((byte & 0xF8) == 0xF0) {
            codePoint = byte & 0x07;
            length = 4;
        } else {
            ++i;
            continue;
        }

        if (i + length > utf8.size()) {
            break;
        }

        bool valid = true;
        for (size_t offset = 1; offset < length; ++offset) {
            const auto continuation = static_cast<unsigned char>(utf8[i + offset]);
            if ((continuation & 0xC0) != 0x80) {
                valid = false;
                break;
            }
            codePoint = (codePoint << 6) | (continuation & 0x3F);
        }
        if (!valid) {
            ++i;
            continue;
        }

        i += length;

        if (codePoint <= 0xFFFF) {
            utf16.push_back(static_cast<char16_t>(codePoint));
        } else {
            codePoint -= 0x10000;
            utf16.push_back(static_cast<char16_t>(0xD800 + (codePoint >> 10)));
            utf16.push_back(static_cast<char16_t>(0xDC00 + (codePoint & 0x3FF)));
        }
    }

    return env->NewString(
        reinterpret_cast<const jchar *>(utf16.data()),
        static_cast<jsize>(utf16.size()));
}

jstring propertyValue(
    JNIEnv *env,
    const TagLib::PropertyMap &properties,
    const char *key) {
    const auto it = properties.find(TagLib::String(key, TagLib::String::UTF8));
    if (it == properties.end() || it->second.isEmpty()) {
        return nullptr;
    }
    return toJString(env, it->second.front().to8Bit(true));
}

jbyteArray pictureData(JNIEnv *env, const TagLib::FileRef &file) {
    const auto pictures = file.file()->complexProperties("PICTURE");
    if (pictures.isEmpty()) {
        return nullptr;
    }

    const TagLib::ByteVector data =
        pictures.front().value("data").value<TagLib::ByteVector>();
    if (data.isEmpty()) {
        return nullptr;
    }

    auto *bytes = env->NewByteArray(static_cast<jsize>(data.size()));
    if (bytes == nullptr) {
        return nullptr;
    }
    env->SetByteArrayRegion(
        bytes,
        0,
        static_cast<jsize>(data.size()),
        reinterpret_cast<const jbyte *>(data.data()));
    return bytes;
}

const char *imageMimeType(const std::vector<unsigned char> &data) {
    if (data.size() >= 8 && data[0] == 0x89 && data[1] == 0x50 &&
        data[2] == 0x4E && data[3] == 0x47) {
        return "image/png";
    }
    if (data.size() >= 3 && data[0] == 0xFF && data[1] == 0xD8 &&
        data[2] == 0xFF) {
        return "image/jpeg";
    }
    if (data.size() >= 6 && data[0] == 0x47 && data[1] == 0x49 &&
        data[2] == 0x46 && data[3] == 0x38) {
        return "image/gif";
    }
    if (data.size() >= 2 && data[0] == 0x42 && data[1] == 0x4D) {
        return "image/bmp";
    }
    return "image/jpeg";
}

void putProperty(
    JNIEnv *env,
    TagLib::PropertyMap &properties,
    const char *key,
    jstring value) {
    if (value == nullptr) {
        return;
    }

    const std::string utf8 = toUtf8(env, value);
    if (utf8.empty()) {
        return;
    }

    TagLib::StringList values;
    values.append(TagLib::String(utf8, TagLib::String::UTF8));
    properties[TagLib::String(key, TagLib::String::UTF8)] = values;
}

}  // namespace

extern "C" JNIEXPORT jobject JNICALL
Java_dev_benyamin_lethe_data_tags_TagLibBridge_read(
    JNIEnv *env,
    jobject /* thiz */,
    jstring path) {
    const std::string nativePath = toUtf8(env, path);
    if (nativePath.empty()) {
        return nullptr;
    }

    TagLib::FileRef file(nativePath.c_str());
    if (file.isNull() || file.file() == nullptr) {
        return nullptr;
    }

    const TagLib::PropertyMap properties = file.file()->properties();

    const jstring title = propertyValue(env, properties, "TITLE");
    const jstring artist = propertyValue(env, properties, "ARTIST");
    const jstring album = propertyValue(env, properties, "ALBUM");
    const jstring albumArtist = propertyValue(env, properties, "ALBUMARTIST");
    const jstring year = propertyValue(env, properties, "DATE");
    const jstring track = propertyValue(env, properties, "TRACKNUMBER");
    const jstring disc = propertyValue(env, properties, "DISCNUMBER");
    const jstring genre = propertyValue(env, properties, "GENRE");
    const jstring composer = propertyValue(env, properties, "COMPOSER");
    const jstring comment = propertyValue(env, properties, "COMMENT");
    const jbyteArray artwork = pictureData(env, file);

    const TagLib::AudioProperties *audio = file.audioProperties();
    const jlong durationMs = audio != nullptr ? audio->lengthInMilliseconds() : 0;
    const jint sampleRate = audio != nullptr ? audio->sampleRate() : 0;
    const jint channels = audio != nullptr ? audio->channels() : 0;
    const jint bitRate = audio != nullptr ? audio->bitrate() : 0;

    jclass tagsClass = env->FindClass(kNativeTagsClass);
    if (tagsClass == nullptr) {
        return nullptr;
    }

    const jmethodID constructor =
        env->GetMethodID(tagsClass, "<init>", kNativeTagsSignature);
    if (constructor == nullptr) {
        env->DeleteLocalRef(tagsClass);
        return nullptr;
    }

    jobject result = env->NewObject(
        tagsClass,
        constructor,
        title,
        artist,
        album,
        albumArtist,
        year,
        track,
        disc,
        genre,
        composer,
        comment,
        artwork,
        durationMs,
        sampleRate,
        channels,
        bitRate);

    env->DeleteLocalRef(tagsClass);
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_dev_benyamin_lethe_data_tags_TagLibBridge_write(
    JNIEnv *env,
    jobject /* thiz */,
    jstring path,
    jobject tags) {
    const std::string nativePath = toUtf8(env, path);
    if (nativePath.empty() || tags == nullptr) {
        return JNI_FALSE;
    }

    TagLib::FileRef file(nativePath.c_str());
    if (file.isNull() || file.file() == nullptr) {
        return JNI_FALSE;
    }

    jclass tagsClass = env->GetObjectClass(tags);
    if (tagsClass == nullptr) {
        return JNI_FALSE;
    }

    const auto getter = [env, tags, tagsClass](const char *name) -> jstring {
        const jmethodID method = env->GetMethodID(
            tagsClass,
            name,
            "()Ljava/lang/String;");
        if (method == nullptr) {
            return nullptr;
        }
        return static_cast<jstring>(env->CallObjectMethod(tags, method));
    };

    TagLib::PropertyMap properties;
    putProperty(env, properties, "TITLE", getter("getTitle"));
    putProperty(env, properties, "ARTIST", getter("getArtist"));
    putProperty(env, properties, "ALBUM", getter("getAlbum"));
    putProperty(env, properties, "ALBUMARTIST", getter("getAlbumArtist"));
    putProperty(env, properties, "DATE", getter("getYear"));
    putProperty(env, properties, "TRACKNUMBER", getter("getTrack"));
    putProperty(env, properties, "DISCNUMBER", getter("getDisc"));
    putProperty(env, properties, "GENRE", getter("getGenre"));
    putProperty(env, properties, "COMPOSER", getter("getComposer"));
    putProperty(env, properties, "COMMENT", getter("getComment"));

    file.file()->setProperties(properties);

    const jmethodID artworkGetter = env->GetMethodID(
        tagsClass,
        "getArtwork",
        "()[B");
    if (artworkGetter != nullptr) {
        auto *artwork =
            static_cast<jbyteArray>(env->CallObjectMethod(tags, artworkGetter));
        TagLib::List<TagLib::VariantMap> pictures;

        if (artwork != nullptr) {
            const jsize length = env->GetArrayLength(artwork);
            if (length > 0) {
                std::vector<unsigned char> bytes(static_cast<size_t>(length));
                env->GetByteArrayRegion(
                    artwork,
                    0,
                    length,
                    reinterpret_cast<jbyte *>(bytes.data()));

                TagLib::VariantMap picture;
                picture.insert(
                    "data",
                    TagLib::ByteVector(
                        reinterpret_cast<const char *>(bytes.data()),
                        bytes.size()));
                picture.insert(
                    "mimeType",
                    TagLib::String(
                        imageMimeType(bytes),
                        TagLib::String::UTF8));
                picture.insert(
                    "pictureType",
                    TagLib::String("Front Cover", TagLib::String::UTF8));
                picture.insert(
                    "description",
                    TagLib::String("", TagLib::String::UTF8));
                picture.insert("width", 0);
                picture.insert("height", 0);
                picture.insert("numColors", 0);
                picture.insert("colorDepth", 0);
                pictures.append(picture);
            }
            env->DeleteLocalRef(artwork);
        }

        file.file()->setComplexProperties("PICTURE", pictures);
    }

    env->DeleteLocalRef(tagsClass);
    return file.save() ? JNI_TRUE : JNI_FALSE;
}
