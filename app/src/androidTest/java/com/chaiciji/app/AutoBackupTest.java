package com.chaiciji.app;

import android.app.job.JobInfo;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.*;
import static com.chaiciji.app.InteractionTest.*;
import static org.junit.Assert.*;

public class AutoBackupTest {
    @org.junit.Rule public final TestHome home=new TestHome(0);
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private static final String PROVIDER="com.android.externalstorage.documents";
    @Test public void requiresLocalTreeAndAReceiptInTheSameFolder(){
        Uri tree=DocumentsContract.buildTreeDocumentUri(PROVIDER,"primary:Documents/Study");
        assertTrue(BackupFolder.local(tree));
        assertFalse(BackupFolder.local(DocumentsContract.buildTreeDocumentUri("com.example.cloud","primary:Study")));
        assertFalse(BackupFolder.local(DocumentsContract.buildTreeDocumentUri(PROVIDER,"primary:")));
        assertFalse(BackupFolder.local(DocumentsContract.buildTreeDocumentUri(PROVIDER,"primary:Documents/../Study")));
        assertFalse(BackupFolder.local(Uri.parse("file:///data/study")));
        String name="拆词记-自动-20261229-183002-12345678-1234-4321-9876-123456789abc.ccj";
        Uri file=DocumentsContract.buildDocumentUriUsingTree(tree,"primary:Documents/Study/"+name);
        assertTrue(BackupFolder.ownedPath(tree,file,false));
        assertFalse(BackupFolder.ownedPath(tree,file,true));
        assertFalse(BackupFolder.ownedPath(tree,DocumentsContract.buildDocumentUriUsingTree(tree,
                "primary:Documents/Study/manual.ccj"),false));
        assertFalse(BackupFolder.ownedPath(tree,DocumentsContract.buildDocumentUriUsingTree(tree,
                "primary:Documents/Other/"+name),false));
        assertFalse(BackupFolder.ownedPath(tree,DocumentsContract.buildDocumentUriUsingTree(tree,
                "primary:Documents/Study/sub/"+name),false));
        assertFalse(BackupFolder.ownedPath(tree,DocumentsContract.buildDocumentUriUsingTree(tree,
                "primary:Documents/Study/"+name.replace("12345678","--------")),false));
    }
    @Test public void cancelledPreviewDropsItsPrivateFileWithoutErasingTheUndoArchive()throws Exception{
        File undo=File.createTempFile("undo-test-",".ccj",context.getCacheDir());
        File temporary=File.createTempFile("encrypted-test-",".ccj",context.getCacheDir());
        try{
            BackupPages.Transfer transfer=new BackupPages.Transfer();
            transfer.undo=true;transfer.source=undo;transfer.clear();
            assertTrue(undo.exists());
            transfer.source=temporary;transfer.needsPassword=true;
            ProtectedFile.Credentials key=ProtectedFile.fromDevice(new byte[48]);
            transfer.credential=key;transfer.clear();
            assertFalse(temporary.exists());assertFalse(transfer.needsPassword);
            assertNull(transfer.source);assertNull(transfer.credential);
            assertThrows(IllegalStateException.class,key::encoded);
        }finally{undo.delete();temporary.delete();}
    }
    @Test public void offlineDailyJobAndPersistableLocalPicker(){
        Intent picker=AutoBackup.picker();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE,picker.getAction());
        assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        int grants=Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION
                |Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        assertEquals(grants,picker.getFlags()&grants);
        JobInfo spec=AutoBackup.job(context);
        assertTrue(spec.isPeriodic());assertTrue(spec.isPersisted());
        assertEquals(TimeUnit.DAYS.toMillis(1),spec.getIntervalMillis());
        assertNull(spec.getRequiredNetwork());
        assertEquals(AutoBackupJob.class.getName(),spec.getService().getClassName());
    }
    @Test public void cancellingConsentDoesNotGrantAccessAndManualBackupRemainsAvailable(){
        Assume.assumeTrue(AutoBackup.status(context).tree()==null);
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            scene.onActivity(a->control(a,"我的").performClick());
            await(scene,"数据备份与恢复");
            scene.onActivity(a->control(a,"数据备份与恢复").performClick());
            await(scene,"开启自动备份");
            scene.onActivity(a->{
                control(a,"开启自动备份").performClick();
                View dialog=a.u.modal.getWindow().getDecorView();
                assertNotNull(textStartingWith(dialog,"备份未加密"));
                assertNotNull(find(dialog,"选择文件夹"));
                a.u.modal.cancel();
            });
            scene.recreate();await(scene,"开启自动备份");
            scene.onActivity(a->{
                assertTrue(control(a,"导出备份").isEnabled());
                assertTrue(control(a,"选择备份文件").isEnabled());
            });
            assertNull(AutoBackup.status(context).tree());
        }
    }
    @Test public void backgroundSnapshotCanBePreviewedWithoutReplacingAnything() throws Exception {
        File file=File.createTempFile("auto-backup-test-",".ccj",context.getCacheDir());
        Store app=(Store)context.getApplicationContext();
        try(ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)){
            await(scene,"我的词书");
            Store.Catalog catalog=app.backupSnapshot(file).get(15,TimeUnit.SECONDS);
            Backup.Report background=Backup.inspect(app,catalog,file);
            CountDownLatch done=new CountDownLatch(1);
            AtomicReference<Exception> failure=new AtomicReference<>();
            AtomicReference<Backup.Report> preview=new AtomicReference<>();
            AtomicReference<File> before=new AtomicReference<>(),after=new AtomicReference<>();
            app.update(local->{
                before.set(Backup.previous(local));
                preview.set(Backup.inspect(local,file));
                after.set(Backup.previous(local));
            },state->done.countDown(),e->{failure.set(e);done.countDown();});
            assertTrue(done.await(15,TimeUnit.SECONDS));
            assertNull(failure.get());
            assertTrue(preview.get().created>0);
            assertEquals(background.digest,preview.get().digest);
            assertEquals(before.get(),after.get());
        }finally{file.delete();}
    }
}
