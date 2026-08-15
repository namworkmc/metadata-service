package com.videolab.metadata.grpc;

import com.videolab.metadata.entity.VideoEntity;
import com.videolab.metadata.repository.VideoRepository;
import com.videolab.proto.v1.CreateVideoRequest;
import com.videolab.proto.v1.CreateVideoResponse;
import com.videolab.proto.v1.GetVideoRequest;
import com.videolab.proto.v1.GetVideoResponse;
import com.videolab.proto.v1.ListVideosRequest;
import com.videolab.proto.v1.ListVideosResponse;
import com.videolab.proto.v1.UpdateVideoStatusRequest;
import com.videolab.proto.v1.UpdateVideoStatusResponse;
import com.videolab.proto.v1.VideoInfo;
import com.videolab.proto.v1.VideoMetadataServiceGrpc;
import com.videolab.proto.v1.VideoStatus;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.grpc.server.service.GrpcService;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@GrpcService
public class VideoMetadataGrpcService extends VideoMetadataServiceGrpc.VideoMetadataServiceImplBase {

    private final VideoRepository videoRepository;

    public VideoMetadataGrpcService(VideoRepository videoRepository) {
        this.videoRepository = videoRepository;
    }

    @Override
    public void createVideo(CreateVideoRequest request, StreamObserver<CreateVideoResponse> responseObserver) {
        String videoId = request.getVideoId();
        if (videoId == null || videoId.isBlank()) {
            videoId = UUID.randomUUID().toString();
        }
        Optional<VideoEntity> existing = videoRepository.findByVideoId(videoId);
        if (existing.isPresent()) {
            VideoEntity entity = existing.get();
            if (matches(entity, request)) {
                responseObserver.onNext(CreateVideoResponse.newBuilder().setVideo(toVideoInfo(entity)).build());
                responseObserver.onCompleted();
            } else {
                responseObserver.onError(Status.ALREADY_EXISTS
                        .withDescription("video_id already exists for a different upload: " + videoId)
                        .asRuntimeException());
            }
            return;
        }
        long now = System.currentTimeMillis();
        VideoEntity entity = new VideoEntity();
        entity.setVideoId(videoId);
        entity.setTitle(request.getTitle());
        entity.setStatus(VideoEntity.VideoStatus.UPLOADED);
        entity.setBucket(request.getBucket());
        entity.setOriginalKey(request.getOriginalKey());
        entity.setContentType(request.getContentType());
        entity.setSizeBytes(request.getSizeBytes());
        entity.setCreatedAtEpochMs(now);
        entity.setUpdatedAtEpochMs(now);
        videoRepository.save(entity);
        responseObserver.onNext(CreateVideoResponse.newBuilder().setVideo(toVideoInfo(entity)).build());
        responseObserver.onCompleted();
    }

    @Override
    public void updateVideoStatus(UpdateVideoStatusRequest request,
                                  StreamObserver<UpdateVideoStatusResponse> responseObserver) {
        Optional<VideoEntity> existing = videoRepository.findByVideoId(request.getVideoId());
        if (existing.isEmpty()) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("video not found: " + request.getVideoId())
                    .asRuntimeException());
            return;
        }
        VideoEntity entity = existing.get();
        VideoEntity.VideoStatus requestedStatus;
        try {
            requestedStatus = toEntityStatus(request.getStatus());
        } catch (IllegalArgumentException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("invalid status: " + request.getStatus())
                    .asRuntimeException());
            return;
        }
        VideoEntity.VideoStatus currentStatus = entity.getStatus();
        if (!isLegalTransition(currentStatus, requestedStatus)) {
            responseObserver.onError(Status.FAILED_PRECONDITION
                    .withDescription("illegal status transition from " + currentStatus + " to " + requestedStatus)
                    .asRuntimeException());
            return;
        }
        entity.setStatus(requestedStatus);
        entity.setProcessedKey(request.getProcessedKey());
        entity.setDurationSeconds(request.getDurationSeconds());
        entity.setFailureReason(request.getFailureReason());
        entity.setUpdatedAtEpochMs(System.currentTimeMillis());
        videoRepository.save(entity);
        responseObserver.onNext(UpdateVideoStatusResponse.newBuilder().setVideo(toVideoInfo(entity)).build());
        responseObserver.onCompleted();
    }

    private boolean isLegalTransition(VideoEntity.VideoStatus current, VideoEntity.VideoStatus requested) {
        return switch (current) {
            case UPLOADED -> requested == VideoEntity.VideoStatus.PROCESSING;
            case PROCESSING -> requested == VideoEntity.VideoStatus.PROCESSED
                    || requested == VideoEntity.VideoStatus.FAILED;
            default -> false;
        };
    }

    @Override
    public void getVideo(GetVideoRequest request, StreamObserver<GetVideoResponse> responseObserver) {
        Optional<VideoEntity> existing = videoRepository.findByVideoId(request.getVideoId());
        if (existing.isEmpty()) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("video not found: " + request.getVideoId())
                    .asRuntimeException());
            return;
        }
        responseObserver.onNext(GetVideoResponse.newBuilder().setVideo(toVideoInfo(existing.get())).build());
        responseObserver.onCompleted();
    }

    @Override
    public void listVideos(ListVideosRequest request, StreamObserver<ListVideosResponse> responseObserver) {
        List<VideoEntity> entities = videoRepository.findAll();
        int limit = request.getLimit();
        if (limit > 0 && entities.size() > limit) {
            entities = entities.subList(0, limit);
        }
        ListVideosResponse.Builder builder = ListVideosResponse.newBuilder();
        for (VideoEntity entity : entities) {
            builder.addVideos(toVideoInfo(entity));
        }
        responseObserver.onNext(builder.build());
        responseObserver.onCompleted();
    }

    private boolean matches(VideoEntity entity, CreateVideoRequest request) {
        return equals(entity.getTitle(), request.getTitle())
                && equals(entity.getBucket(), request.getBucket())
                && equals(entity.getOriginalKey(), request.getOriginalKey())
                && equals(entity.getContentType(), request.getContentType())
                && entity.getSizeBytes() == request.getSizeBytes();
    }

    private boolean equals(String a, String b) {
        return a == null ? b == null || b.isEmpty() : a.equals(b);
    }

    private VideoEntity.VideoStatus toEntityStatus(VideoStatus status) {
        return switch (status) {
            case UPLOADED -> VideoEntity.VideoStatus.UPLOADED;
            case PROCESSING -> VideoEntity.VideoStatus.PROCESSING;
            case PROCESSED -> VideoEntity.VideoStatus.PROCESSED;
            case FAILED -> VideoEntity.VideoStatus.FAILED;
            default -> throw new IllegalArgumentException("invalid status: " + status);
        };
    }

    private VideoStatus toProtoStatus(VideoEntity.VideoStatus status) {
        return switch (status) {
            case UPLOADED -> VideoStatus.UPLOADED;
            case PROCESSING -> VideoStatus.PROCESSING;
            case PROCESSED -> VideoStatus.PROCESSED;
            case FAILED -> VideoStatus.FAILED;
            default -> VideoStatus.UNKNOWN;
        };
    }

    private VideoInfo toVideoInfo(VideoEntity entity) {
        return VideoInfo.newBuilder()
                .setVideoId(entity.getVideoId())
                .setTitle(entity.getTitle() == null ? "" : entity.getTitle())
                .setStatus(toProtoStatus(entity.getStatus()))
                .setBucket(entity.getBucket() == null ? "" : entity.getBucket())
                .setOriginalKey(entity.getOriginalKey() == null ? "" : entity.getOriginalKey())
                .setProcessedKey(entity.getProcessedKey() == null ? "" : entity.getProcessedKey())
                .setContentType(entity.getContentType() == null ? "" : entity.getContentType())
                .setSizeBytes(entity.getSizeBytes())
                .setDurationSeconds(entity.getDurationSeconds())
                .setFailureReason(entity.getFailureReason() == null ? "" : entity.getFailureReason())
                .setCreatedAtEpochMs(entity.getCreatedAtEpochMs())
                .setUpdatedAtEpochMs(entity.getUpdatedAtEpochMs())
                .build();
    }
}
