# YuNet, the album's face finder

`app/src/main/resources/album_faces.bin` holds the weights of `face_detection_yunet_2023mar.onnx`
(OpenCV Zoo, MIT licence, Copyright (c) 2020 Shiqi Yu): every convolution's weights and then its
biases, in the order of the graph, as 32-bit floats (53,104 of them). Nothing else of the model or of
OpenCV is in the app: `album/AlbumFaces.kt` runs it in plain Kotlin, on the box itself. It finds where
faces are, never whose they are, and no picture leaves the box.
