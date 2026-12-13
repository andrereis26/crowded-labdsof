import 'dart:typed_data';

import 'package:image_picker/image_picker.dart';

/// The largest photo a report takes: 5 MB, as Core accepts.
const maxPhotoBytes = 5 * 1024 * 1024;

/// Where a report's photo comes from.
enum PhotoSource { camera, gallery }

/// The photo chosen for a report.
class ReportPhoto {
  const ReportPhoto(this.bytes, this.name);

  final Uint8List bytes;
  final String name;

  /// The media type read from the content: JPEG, PNG or WebP; null for any
  /// other file.
  String? get mediaType {
    bool starts(List<int> signature, [int offset = 0]) =>
        bytes.length >= offset + signature.length &&
        Iterable<int>.generate(signature.length)
            .every((i) => bytes[offset + i] == signature[i]);
    if (starts(const [0xFF, 0xD8, 0xFF])) return 'image/jpeg';
    if (starts(const [0x89, 0x50, 0x4E, 0x47])) return 'image/png';
    if (starts('RIFF'.codeUnits) && starts('WEBP'.codeUnits, 8)) {
      return 'image/webp';
    }
    return null;
  }

  /// Why Core would refuse it, worded for the participant; null when it would
  /// not.
  String? get refusal => bytes.length > maxPhotoBytes
      ? 'A foto tem mais de 5 MB. Escolhe outra.'
      : mediaType == null
      ? 'Usa uma foto JPEG, PNG ou WebP.'
      : null;
}

/// Takes or chooses a photo.
abstract interface class PhotoPicker {
  /// The photo, or null when the participant gave up or it cannot be read.
  Future<ReportPhoto?> pick(PhotoSource source);
}

/// [PhotoPicker] with the device's camera and gallery.
class DevicePhotoPicker implements PhotoPicker {
  const DevicePhotoPicker();

  @override
  Future<ReportPhoto?> pick(PhotoSource source) async {
    final file = await ImagePicker().pickImage(
      source: source == PhotoSource.camera
          ? ImageSource.camera
          : ImageSource.gallery,
      // Keeps a phone's photo well under the limit.
      maxWidth: 2048,
      maxHeight: 2048,
      imageQuality: 85,
    );
    if (file == null) return null;
    return ReportPhoto(await file.readAsBytes(), file.name);
  }
}
