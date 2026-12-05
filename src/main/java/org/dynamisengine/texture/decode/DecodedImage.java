package org.dynamisengine.texture.decode;

import org.dynamisengine.texture.image.Image;

/** Stored pixels and their source colour information.
 *
 * @param image decoded pixels
 * @param metadata source declarations and effective interpretation
 */
public record DecodedImage(Image image, ImageMetadata metadata) {}
