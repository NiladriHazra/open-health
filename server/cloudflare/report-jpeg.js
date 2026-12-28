// Android sends a freshly encoded, single-scan baseline JPEG with all APP and COM
// segments removed. Validate the container without decoding pixels in the Worker.
export const maxJpegBytes = 512 * 1024;

export function checkScreenshot(encoded) {
  if (typeof encoded !== 'string' || !encoded.length || encoded.length % 4 !== 0) return 400;
  if (encoded.length > 4 * Math.ceil(maxJpegBytes / 3)) return 413;
  let jpeg;
  try { jpeg = atob(encoded); } catch { return 400; }
  if (jpeg.length > maxJpegBytes) return 413;
  if (btoa(jpeg) !== encoded) return 400;
  return baselineJpeg(jpeg) ? 200 : 400;
}

function baselineJpeg(data) {
  const byte = i => data.charCodeAt(i);
  const word = i => byte(i) * 256 + byte(i + 1);
  if (word(0) !== 0xffd8) return false;
  let pos = 2;
  const components = new Map();
  const quantization = new Set();
  const huffman = new Set();
  while (pos + 4 <= data.length) {
    const marker = word(pos);
    const size = word(pos + 2);
    const end = pos + 2 + size;
    pos += 4;
    if (size <= 2 || end > data.length) return false;
    if (marker === 0xffdb) { // Eight-bit quantization tables
      if ((end - pos) % 65 !== 0) return false;
      for (; pos < end; pos += 65) {
        const id = byte(pos);
        if (id > 3 || quantization.has(id)) return false;
        quantization.add(id);
      }
    } else if (marker === 0xffc0) { // One baseline frame
      const height = word(pos + 1), width = word(pos + 3), count = byte(pos + 5);
      if (components.size || byte(pos) !== 8 || (count !== 1 && count !== 3) || size !== 8 + 3 * count ||
          !width || !height || width > 1600 || height > 1600) return false;
      for (pos += 6; pos < end; pos += 3) {
        const id = byte(pos), sampling = byte(pos + 1);
        if (components.has(id) || ![0x11, 0x21, 0x12, 0x22].includes(sampling)) return false;
        components.set(id, byte(pos + 2));
      }
    } else if (marker === 0xffc4) { // Huffman table definitions
      while (pos < end) {
        if (pos + 17 > end) return false;
        const id = byte(pos++);
        if (![0, 1, 0x10, 0x11].includes(id) || huffman.has(id)) return false;
        huffman.add(id);
        let symbols = 0;
        for (let i = 0; i < 16; i++) symbols += byte(pos++);
        if (!symbols || symbols > 256 || pos + symbols > end) return false;
        pos += symbols;
      }
    } else if (marker === 0xffda) { // Single scan covering every frame component
      const count = byte(pos++);
      if (!count || count !== components.size || size !== 6 + 2 * count) return false;
      for (let i = 0; i < count; i++) {
        const id = byte(pos++), tables = byte(pos++);
        if (!quantization.has(components.get(id)) || !huffman.has(tables >> 4) ||
            !huffman.has(0x10 | (tables & 15))) return false;
        components.delete(id);
      }
      if (word(pos) !== 0x003f || byte(pos + 2) !== 0 || end + 2 >= data.length) return false;
      // 0xff is always escaped in entropy data. Reject extra scans, comments,
      // EXIF/GPS, thumbnails, bytes after EOI and incomplete marker sequences.
      for (pos = end; pos < data.length; pos++) {
        if (byte(pos) !== 0xff) continue;
        if (byte(pos + 1) === 0) { pos++; continue; }
        return byte(pos + 1) === 0xd9 && pos + 2 === data.length;
      }
      return false;
    } else {
      return false;
    }
  }
  return false;
}
