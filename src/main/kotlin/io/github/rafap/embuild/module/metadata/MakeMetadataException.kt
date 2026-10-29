package io.github.rafap.embuild.module.metadata

class MakeMetadataException(line: Int, message: String) :
    RuntimeException("Line $line: $message")