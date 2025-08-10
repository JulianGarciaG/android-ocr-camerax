package com.curso.ocrapplication

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.method.ScrollingMovementMethod
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.camera.core.ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST

class MainActivity : AppCompatActivity() {

//    lateinit var cameraImage: ImageView
    lateinit var btnImageCapture: Button
    lateinit var btnChoosePicture: Button
    lateinit var btnCopy: Button
    lateinit var textResult: TextView

    var currentPhotoPath:String? = null

    lateinit var requestPermissionLauncher:ActivityResultLauncher<String>
    lateinit var takePictureLauncher: ActivityResultLauncher<Uri>
    lateinit var choosePictureLauncher: ActivityResultLauncher<String>


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initUI()

        checkPermission()

        startCamera()

    }

    private fun checkPermission() {
        requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()){
            isGranted ->
            if(isGranted){
                //captureImage()
            }else{
                Toast.makeText(applicationContext,"No tiene permisos para acceder a la Camara",Toast.LENGTH_SHORT).show()
            }
        }
        takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()){
            success ->
            if(success){
                currentPhotoPath?.let { path ->
                    val bitmap = BitmapFactory.decodeFile(path)
//                    cameraImage.setImageBitmap(bitmap)
                    recognizeText(bitmap)

                }
            }

        }
        choosePictureLauncher = registerForActivityResult(ActivityResultContracts.GetContent()){
                uri:Uri?->
            uri?.let{
                val inputStream = contentResolver.openInputStream(it)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                recognizeText(bitmap)

            }

        }

    }

    private fun initUI() {
//        cameraImage = findViewById(R.id.cameraImage)
        btnImageCapture = findViewById(R.id.btnImageCapture)
        btnChoosePicture = findViewById(R.id.btnChoosePicture)
        btnCopy = findViewById(R.id.copiTextBtn)
        textResult = findViewById(R.id.textResult)

        btnImageCapture.setOnClickListener {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            captureImage()
        }
        btnChoosePicture.setOnClickListener {
            requestPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
               choosePictureLauncher.launch("image/*")

        }
    }

    private fun createImageFile():File{
        val timestamp:String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir : File? = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile("JPEG_${timestamp}_",".jpg",storageDir).apply {
            currentPhotoPath = absolutePath
        }
    }

    private fun captureImage(){
        val photoFile :File? = try {
            createImageFile()
        }catch (ex:IOException) {
            Toast.makeText(applicationContext, "Error al crear la imagen", Toast.LENGTH_SHORT).show()
            null
        }
        photoFile.also {
            val photoUri:Uri = FileProvider.getUriForFile(this,"${applicationContext.packageName}.provider",it)
            takePictureLauncher.launch(photoUri)
        }
    }

    private fun recognizeText(bitmapImage: Bitmap){
        val image = InputImage.fromBitmap(bitmapImage, 0)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        recognizer.process(image).addOnSuccessListener { myOCRText ->
            textResult.text = myOCRText.text
            textResult.movementMethod = ScrollingMovementMethod()
            btnCopy.visibility = android.view.View.VISIBLE
            btnCopy.setOnClickListener {
                val clipboard = ContextCompat.getSystemService(this,android.content.ClipboardManager::class.java)
                val clip = android.content.ClipData.newPlainText("Texto extraido",myOCRText.text)
                clipboard?.setPrimaryClip(clip)
                Toast.makeText(applicationContext, "Texto copiado", Toast.LENGTH_SHORT).show()
            }
        }.addOnFailureListener { e->
            Toast.makeText(applicationContext, "Fallo extraccion: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(findViewById<PreviewView>(R.id.previewView).surfaceProvider)
            }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(ContextCompat.getMainExecutor(this), TextAnalyzer())
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalyzer)
            } catch (exc: Exception) {
                Toast.makeText(this, "Error al iniciar cámara: ${exc.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    inner class TextAnalyzer : ImageAnalysis.Analyzer {
        private val recognizer: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        override fun analyze(imageProxy: ImageProxy) {
            val mediaImage = imageProxy.image
            if (mediaImage != null) {
                val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

                recognizer.process(inputImage)
                    .addOnSuccessListener { result ->
                        runOnUiThread {
                            textResult.text = result.text
                            btnCopy.visibility = Button.VISIBLE
                        }
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(applicationContext, "Error OCR: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                    .addOnCompleteListener {
                        imageProxy.close()
                    }
            } else {
                imageProxy.close()
            }
        }
    }


}