# NanoDet, the album's finder of people and animals

`app/src/main/resources/album_folk.bin` holds the weights of `object_detection_nanodet_2022nov.onnx`
(NanoDet-m by RangiLyu, Apache License 2.0, as published in the OpenCV Zoo), changed here: each
convolution's weights are kept as 8-bit whole numbers with one scale for each sheet it makes, and of the
eighty kinds of things it knew only people and ten animals are left. For every convolution in the order
of the graph: the scales and the biases as 32-bit floats, then the weights. Nothing else of the model or
of OpenCV is in the app: `album/AlbumFolk.kt` runs it in plain Kotlin, on the box itself. It finds where
somebody is, never who, and no picture leaves the box.
