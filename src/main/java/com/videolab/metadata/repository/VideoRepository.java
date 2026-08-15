package com.videolab.metadata.repository;

import com.videolab.metadata.entity.VideoEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VideoRepository extends JpaRepository<VideoEntity, String> {

    Optional<VideoEntity> findByVideoId(String videoId);
}
