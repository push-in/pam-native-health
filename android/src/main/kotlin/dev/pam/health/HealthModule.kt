package dev.pam.health
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import dev.pam.nativeapp.ActivityResultHost
import dev.pam.nativeapp.PermissionHost
import dev.pam.nativeapp.modules.*
import dev.pam.nativeapp.protocol.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.reflect.KClass
/**
 * @param declaredPermissions null reads the app's manifest; tests pass the permissions an app declares.
 */
class HealthModule(private val context:Context,private val declaredPermissions:Set<String>?=null):NativeModule{private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO);private val main=Handler(Looper.getMainLooper())
 /** Permissions in the app's merged manifest: the app lists the health types it uses in "android.permissions". */
 private val declared:Set<String> by lazy{declaredPermissions?:runCatching{val packages=context.packageManager;val info=if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.TIRAMISU)packages.getPackageInfo(context.packageName,PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())) else @Suppress("DEPRECATION") packages.getPackageInfo(context.packageName,PackageManager.GET_PERMISSIONS);info.requestedPermissions.orEmpty().toSet()}.getOrDefault(emptySet())}
 override fun invoke(method:String,payload:ByteArray,completion:ModuleCompletion){val v=runCatching{WireMap.decode(payload)}.getOrElse{completion.fail(it);return};when(method){"availability"->completion.ok(mapOf("availability" to WireValue.Integer(when(HealthConnectClient.getSdkStatus(context)){HealthConnectClient.SDK_AVAILABLE->1;HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED->3;else->2})));"authorize"->authorize(v,completion);"privacyPolicy"->runCatching{HealthPrivacyPolicy.store(context,v.text("url"))}.onSuccess{completion.ok()}.onFailure{completion.fail(it)};else->scope.launch{runCatching{when(method){"needsAuthorization"->needsAuthorization(v);"read"->read(v);"write"->write(v);else->error("Unknown method: $method")}}.onSuccess{completion.ok(it)}.onFailure{completion.fail(it)}}}}
 private fun client()=HealthConnectClient.getOrCreate(context)
 /**
  * Opens the Health Connect screen and answers with the requested types the user granted, once the
  * screen closes. Types the app does not declare fail before the screen opens: Health Connect would
  * not offer them, and the app would read the refusal as the user's.
  */
 private fun authorize(v:Map<String,WireValue>,completion:ModuleCompletion){
  val(read,write,requested)=runCatching{val r=types(v,"read");val w=types(v,"write");Triple(r,w,HealthPermissions.requested(r,w))}.getOrElse{completion.fail(it);return}
  val undeclared=HealthPermissions.undeclared(requested,declared)
  if(undeclared.isNotEmpty()){completion.fail(IllegalStateException(HealthPermissions.configurationError(undeclared)));return}
  if(HealthPrivacyPolicy.load(context)==null){completion.fail(IllegalStateException(HealthPrivacyPolicy.MISSING));return}
  val host=context as? ActivityResultHost
  if(host==null){completion.fail(IllegalStateException("Health authorization requires the PAM Native activity."));return}
  main.post{
   if(!host.isActivityResultHostActive){completion.fail(IllegalStateException("Health authorization requires a visible activity."));return@post}
   // The screen's own result covers only this request; the client knows every grant the app holds.
   val answer={
    scope.launch{runCatching{client().permissionController.getGrantedPermissions()}.onSuccess{granted->
     val(r,w)=HealthPermissions.grantedTypes(granted,read,write)
     completion.ok(mapOf("read" to WireValue.Text(JSONArray(r).toString()),"write" to WireValue.Text(JSONArray(w).toString())))
    }.onFailure{completion.fail(it)}}
   }
   val intent=PermissionController.createRequestPermissionResultContract().createIntent(context,requested)
   val runtimePermissions=HealthPermissions.runtimeRequest(intent.action,intent.getStringArrayExtra(RequestMultiplePermissions.EXTRA_PERMISSIONS))
   if(runtimePermissions!=null){
    // Android 14+: health permissions are runtime permissions, and the contract's intent is the
    // androidx RequestMultiplePermissions one, which only an ActivityResultRegistry can start.
    // The activity requests them itself; the platform routes them to Health Connect's screen.
    val permissionHost=context as? PermissionHost
    if(permissionHost==null){completion.fail(IllegalStateException("Health authorization requires the PAM Native activity."));return@post}
    runCatching{permissionHost.requestPamPermissionsAgain(runtimePermissions){answer()}}.onFailure{completion.fail(it)}
   }else{
    runCatching{host.launchForResult(intent){_,_->answer()}}.onFailure{completion.fail(it)}
   }
  }
 }
 private fun types(v:Map<String,WireValue>,key:String):List<Int>{val array=JSONArray(v.text(key).ifEmpty{"[]"});return List(array.length()){array.getInt(it)}}
 private suspend fun needsAuthorization(v:Map<String,WireValue>):Map<String,WireValue>{val expected=permissions(v);return mapOf("needed" to WireValue.Flag(!client().permissionController.getGrantedPermissions().containsAll(expected)))}
 private suspend fun read(v:Map<String,WireValue>):Map<String,WireValue>{val type=v.integer("type").toInt();val from=Instant.ofEpochMilli(v.integer("fromMillis"));val to=Instant.ofEpochMilli(v.integer("toMillis"));val limit=v.integer("limit").toInt();val rows=when(type){1->client().readRecords(ReadRecordsRequest(StepsRecord::class,TimeRangeFilter.between(from,to),pageSize=limit)).records.map{row(it.metadata.id,1,it.count.toDouble(),it.startTime,it.endTime,it.metadata.dataOrigin.packageName)};2->client().readRecords(ReadRecordsRequest(HeartRateRecord::class,TimeRangeFilter.between(from,to),pageSize=limit)).records.flatMap{record->record.samples.map{row(record.metadata.id,2,it.beatsPerMinute.toDouble(),it.time,it.time,record.metadata.dataOrigin.packageName)}};3->client().readRecords(ReadRecordsRequest(WeightRecord::class,TimeRangeFilter.between(from,to),pageSize=limit)).records.map{row(it.metadata.id,3,it.weight.inKilograms,it.time,it.time,it.metadata.dataOrigin.packageName)};4->client().readRecords(ReadRecordsRequest(ActiveCaloriesBurnedRecord::class,TimeRangeFilter.between(from,to),pageSize=limit)).records.map{row(it.metadata.id,4,it.energy.inKilocalories,it.startTime,it.endTime,it.metadata.dataOrigin.packageName)};5->client().readRecords(ReadRecordsRequest(SleepSessionRecord::class,TimeRangeFilter.between(from,to),pageSize=limit)).records.map{row(it.metadata.id,5,(it.endTime.toEpochMilli()-it.startTime.toEpochMilli())/60000.0,it.startTime,it.endTime,it.metadata.dataOrigin.packageName)};else->error("Unsupported health type")};return mapOf("json" to WireValue.Text(JSONArray(rows).toString()))}
 private suspend fun write(v:Map<String,WireValue>):Map<String,WireValue>{val type=v.integer("type").toInt();val value=v.decimal("value");val start=Instant.ofEpochMilli(v.integer("startMillis"));val end=Instant.ofEpochMilli(v.integer("endMillis"));val metadata=Metadata.manualEntry(clientRecordId=v.text("id").ifEmpty{java.util.UUID.randomUUID().toString()});val record:Record=when(type){1->StepsRecord(start,null,end,null,value.toLong(),metadata);2->HeartRateRecord(start,null,end,null,listOf(HeartRateRecord.Sample(start,value.toLong())),metadata);3->WeightRecord(start,null,Mass.kilograms(value),metadata);4->ActiveCaloriesBurnedRecord(start,null,end,null,Energy.kilocalories(value),metadata);5->SleepSessionRecord(start,null,end,null,metadata,null,null);else->error("Unsupported health type")};client().insertRecords(listOf(record));return emptyMap()}
 private fun permissions(v:Map<String,WireValue>):Set<String>{val result=mutableSetOf<String>();val read=JSONArray(v.text("read"));for(i in 0 until read.length())result+=HealthPermission.getReadPermission(record(read.getInt(i)));val write=JSONArray(v.text("write"));for(i in 0 until write.length())result+=HealthPermission.getWritePermission(record(write.getInt(i)));return result};private fun record(type:Int):KClass<out Record> = when(type){1->StepsRecord::class;2->HeartRateRecord::class;3->WeightRecord::class;4->ActiveCaloriesBurnedRecord::class;5->SleepSessionRecord::class;else->error("Unsupported health type")};private fun row(id:String,type:Int,value:Double,start:Instant,end:Instant,source:String)=JSONObject().put("id",id).put("type",type).put("value",value).put("startMillis",start.toEpochMilli()).put("endMillis",end.toEpochMilli()).put("source",source);private fun Map<String,WireValue>.text(k:String)=(get(k)as?WireValue.Text)?.value.orEmpty();private fun Map<String,WireValue>.integer(k:String)=(get(k)as?WireValue.Integer)?.value?:0;private fun Map<String,WireValue>.decimal(k:String)=when(val x=get(k)){is WireValue.Decimal->x.value;is WireValue.Integer->x.value.toDouble();else->0.0};private fun ModuleCompletion.ok(v:Map<String,WireValue> = emptyMap())=complete(ModuleResultStatus.SUCCESS,WireMap.encode(v));private fun ModuleCompletion.fail(e:Throwable)=complete(ModuleResultStatus.FAILURE,e.message.orEmpty().take(1024).toByteArray())}
