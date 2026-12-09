package ru.homebooks.library;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ScanActivity extends ComponentActivity {
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    private final AtomicBoolean delivered = new AtomicBoolean(false);
    private final BarcodeScanner scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build());
    private PreviewView preview;
    private TextView message;
    private ProcessCameraProvider provider;
    private Preview boundPreview;
    private ImageAnalysis boundFrames;
    private Camera camera;
    private boolean torch;
    private boolean viewingCard;
    private final ActivityResultLauncher<Intent> bookCard = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        viewingCard=false;
        delivered.set(false);
    });
    private final ActivityResultLauncher<String> permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
        if (granted) startCamera(); else showMessage("Нет доступа к камере. Разрешите его в настройках телефона или введите "+identifierLabel()+" вручную в карточке.");
    });
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        viewingCard=state!=null&&state.getBoolean("viewingCard");
        delivered.set(viewingCard);
        LinearLayout root = Ui.column(this); root.setBackgroundColor(Ui.PAPER); setContentView(root); Ui.insets(root);
        root.addView(Ui.toolbar(this,"Сканирование",this::finish));
        LinearLayout header = Ui.column(this); header.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        message = Ui.muted(this, "", 14); message.setVisibility(View.GONE); header.addView(message);
        String savedTitle = getIntent().getStringExtra("savedTitle");
        if (savedTitle != null && !savedTitle.isEmpty()) {
            Ui.gap(header, 12);
            header.addView(new BookNotice(this, getIntent().getStringExtra("skipIsbn"), savedTitle,
                getIntent().getBooleanExtra("alreadySaved", false), true, id -> {
                    if(delivered.compareAndSet(false,true)){
                        viewingCard=true;
                        bookCard.launch(new Intent(this,AddBookActivity.class).putExtra("isbn",id));
                    }
                }));
        }
        root.addView(header);
        preview = new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setBackground(Ui.round(android.graphics.Color.BLACK,this));preview.setClipToOutline(true);
        LinearLayout.LayoutParams cameraLayout=new LinearLayout.LayoutParams(-1,0,1);cameraLayout.setMargins(Ui.dp(this,16),0,Ui.dp(this,16),0);root.addView(preview,cameraLayout);
        LinearLayout controls=Ui.column(this);controls.setPadding(Ui.dp(this,16),Ui.dp(this,12),Ui.dp(this,16),Ui.dp(this,12));
        Button torchButton=Ui.button(this,"Включить фонарик",()->{});
        torchButton.setOnClickListener(v->{if(camera!=null&&camera.getCameraInfo().hasFlashUnit()){torch=!torch;camera.getCameraControl().enableTorch(torch);torchButton.setText(torch?"Выключить фонарик":"Включить фонарик");}else showMessage("На этой камере нет фонарика.");});
        controls.addView(torchButton,new LinearLayout.LayoutParams(-1,-2));root.addView(controls);Ui.comfortableButtons(controls);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera();
        else permission.launch(Manifest.permission.CAMERA);
    }
    private void showMessage(String text){message.setText(text);message.setVisibility(View.VISIBLE);}
    private String identifierLabel(){
        String type=getIntent().getStringExtra("identifierType");
        return "isbn".equals(type)?"ISBN":"issn".equals(type)?"ISSN":"ISBN или ISSN";
    }
    private boolean deliverBarcode(String raw){
        String type=getIntent().getStringExtra("identifierType");
        String isbn="issn".equals(type)?null:Isbn.normalize(raw);
        String issn="isbn".equals(type)?null:Issn.fromEan13(raw);
        Intent result;
        if(isbn!=null){
            if(isbn.equals(getIntent().getStringExtra("skipIsbn")))return false;
            result=new Intent().putExtra("isbn",isbn);
        }else if(issn!=null)result=new Intent().putExtra("issn",issn);
        else return false;
        if(isDestroyed()||isFinishing()||!delivered.compareAndSet(false,true))return false;
        setResult(RESULT_OK,result);finish();return true;
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("viewingCard",viewingCard);
        super.onSaveInstanceState(state);
    }
    @androidx.annotation.OptIn(markerClass = ExperimentalGetImage.class)
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (isDestroyed() || isFinishing()) return;
            try {
                provider = future.get();
                Preview view = new Preview.Builder().build(); view.setSurfaceProvider(preview.getSurfaceProvider());
                ImageAnalysis frames = new ImageAnalysis.Builder().setTargetResolution(new android.util.Size(1280, 720)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                frames.setAnalyzer(analysis, frame -> {
                    if (delivered.get() || frame.getImage() == null) { frame.close(); return; }
                    try {
                        scanner.process(InputImage.fromMediaImage(frame.getImage(), frame.getImageInfo().getRotationDegrees()))
                            .addOnSuccessListener(codes -> {
                                for (Barcode code : codes) {
                                    if(deliverBarcode(code.getRawValue()))break;
                                }
                            })
                            .addOnFailureListener(e -> {if(!isDestroyed()&&!isFinishing())showMessage("Не удалось распознать штрихкод. Попробуйте ещё раз или введите "+identifierLabel()+" вручную.");})
                            .addOnCompleteListener(task -> frame.close());
                    } catch (RuntimeException e) { frame.close(); }
                });
                releaseCamera();
                boundPreview=view;boundFrames=frames;
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, view, frames);
                preview.setOnTouchListener((v, event) -> {
                    if (event.getAction() == android.view.MotionEvent.ACTION_UP && camera != null) {
                        MeteringPoint point = preview.getMeteringPointFactory().createPoint(event.getX(), event.getY());
                        camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(point).build()); v.performClick();
                    }
                    return true;
                });
            } catch (Exception e) { showMessage("Не удалось открыть камеру. Можно вернуться и ввести "+identifierLabel()+" вручную."); }
        }, ContextCompat.getMainExecutor(this));
    }
    private void releaseCamera(){
        if(boundFrames!=null)boundFrames.clearAnalyzer();
        // The provider is shared by consecutive scan screens. An older screen must
        // never unbind the camera already opened by the next one after a quick duplicate lookup.
        if(provider!=null&&boundPreview!=null&&boundFrames!=null)provider.unbind(boundPreview,boundFrames);
        boundPreview=null;boundFrames=null;camera=null;
    }
    @Override protected void onDestroy() {
        releaseCamera();
        analysis.shutdown(); scanner.close(); super.onDestroy();
    }
}
